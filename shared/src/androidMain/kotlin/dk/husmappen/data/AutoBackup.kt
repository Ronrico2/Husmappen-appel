package dk.husmappen.data

import dk.husmappen.core.tr

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import dk.husmappen.core.todayDate
import dk.husmappen.platform.AndroidPlatform
import dk.husmappen.shared.R
import dk.husmappen.core.BackupSchedule
import dk.husmappen.core.MailAttachment
import dk.husmappen.core.Smtp
import dk.husmappen.core.SmtpConfig
import dk.husmappen.core.SmtpException
import dk.husmappen.core.SmtpSecurity
import dk.husmappen.notify.Reminders
import java.util.concurrent.TimeUnit

/** Sender sikkerhedskopien på mail efter den tidsplan brugeren har valgt. */
object AutoBackup {
    private const val PERIODIC = "auto-backup-periodisk"
    private const val NOW = "auto-backup-nu"

    /** Kaldes ved start og når indstillingerne ændres. */
    fun reschedule(context: Context, store: Store) {
        val wm = WorkManager.getInstance(context)
        val s = store.data.settings
        val sched = BackupSchedule.fromCode(s.autoBackup)
        if (!sched.active || s.mailTo.isBlank() || s.smtpHost.isBlank()) {
            wm.cancelUniqueWork(PERIODIC)
            return
        }
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val periodic = PeriodicWorkRequestBuilder<AutoBackupWorker>(6, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        wm.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, periodic)
        checkNow(context)
    }

    /** Sender straks, hvis tidsplanen siger det er tid. */
    fun checkNow(context: Context) {
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val req = OneTimeWorkRequestBuilder<AutoBackupWorker>().setConstraints(constraints).build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, req)
    }

    /** Sender uanset tidsplanen. Bruges af knappen «Send nu». Returnerer fejltekst eller null. */
    fun sendNow(context: Context, store: Store): String? {
        val s = store.data.settings
        val password = SecretStore.load(context)
        if (s.mailTo.isBlank()) return tr("Skriv modtagerens mailadresse først.")
        if (s.smtpHost.isBlank()) return tr("Vælg mailudbyder eller skriv serveren først.")
        if (s.smtpUser.isNotBlank() && password.isNullOrEmpty()) return tr("Adgangskoden mangler.")
        val file = Backup.export(store).toFile()
        return try {
            val today = todayDate()
            Smtp.send(
                SmtpConfig(s.smtpHost, s.smtpPort, SmtpSecurity.fromCode(s.smtpSecurity), s.smtpUser, password ?: ""),
                s.mailTo,
                tr("Husmappen sikkerhedskopi {0}", today),
                tr("Her er din sikkerhedskopi fra Husmappen.\n\n") +
                    tr("Gem mailen et sikkert sted. For at gendanne: Åbn Husmappen, gå til Mere og vælg «Gendan fra sikkerhedskopi».\n\n") +
                    tr("Filen indeholder alle dine poster, opgaver og bilag. Behandl den som private oplysninger."),
                MailAttachment("husmappen-$today.zip", "application/zip", file),
            )
            store.onMain { store.updateSettings { it.copy(lastAutoBackup = System.currentTimeMillis(), autoBackupError = "", autoBackupErrorAt = 0L) } }
            null
        } catch (e: SmtpException) {
            val msg = e.message ?: tr("Ukendt fejl")
            store.onMain { store.updateSettings { it.copy(autoBackupError = msg, autoBackupErrorAt = System.currentTimeMillis()) } }
            msg
        } catch (e: Exception) {
            val msg = tr("Sendingen mislykkedes ({0}).", e.message ?: e.javaClass.simpleName)
            store.onMain { store.updateSettings { it.copy(autoBackupError = msg, autoBackupErrorAt = System.currentTimeMillis()) } }
            msg
        } finally {
            file.delete()
        }
    }
}

class AutoBackupWorker(context: Context, params: WorkerParameters) : Worker(context, params) {

    @SuppressLint("MissingPermission")
    override fun doWork(): Result {
        val ctx = applicationContext
        val store = (if (AndroidPlatform.isReady) AndroidPlatform.store else null) ?: return Result.success()
        val s = store.data.settings
        val sched = BackupSchedule.fromCode(s.autoBackup)
        if (!sched.active || s.mailTo.isBlank() || s.smtpHost.isBlank()) return Result.success()
        val now = System.currentTimeMillis()
        if (!sched.isDue(s.lastAutoBackup, now)) return Result.success()
        val error = AutoBackup.sendNow(ctx, store) ?: return Result.success()

        // Giv besked højst én gang i døgnet, så fejl ikke bliver til støj.
        val last = s.autoBackupErrorAt
        if (Reminders.hasPermission(ctx) && (last == 0L || now - last > TimeUnit.HOURS.toMillis(24))) {
            Reminders.ensureChannel(ctx)
            val open = PendingIntent.getActivity(ctx, 0, (ctx.packageManager.getLaunchIntentForPackage(ctx.packageName) ?: Intent()), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val n = NotificationCompat.Builder(ctx, Reminders.CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(tr("Sikkerhedskopien blev ikke sendt"))
                .setContentText(error)
                .setStyle(NotificationCompat.BigTextStyle().bigText(error))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(ctx).notify(2, n)
        }
        // Prøv igen ved næste tjek. Ingen grund til at presse på med hurtige gentagelser.
        return Result.success()
    }
}
