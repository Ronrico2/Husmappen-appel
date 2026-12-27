package dk.husmappen.notify

import dk.husmappen.core.tr

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import dk.husmappen.core.todayDate
import dk.husmappen.shared.R
import dk.husmappen.core.ItemAttention
import dk.husmappen.core.Logic
import dk.husmappen.core.Serialization
import dk.husmappen.core.TaskAttention
import java.io.File
import kotlinx.datetime.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

object Reminders {
    const val CHANNEL = "paamindelser"
    private const val WORK = "daglig-paamindelse"

    fun ensureChannel(context: Context) {
        val mgr = context.getSystemService(NotificationManager::class.java)
        val ch = NotificationChannel(CHANNEL, tr("Påmindelser"), NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = tr("Opgaver der forfalder og garantier der udløber")
        }
        mgr.createNotificationChannel(ch)
    }

    /** Planlægger et dagligt tjek omkring kl. 8. */
    fun schedule(context: Context) {
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(8, 0)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val delay = Duration.between(now, next).toMillis()
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
    }

    fun hasPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
}

class ReminderWorker(context: Context, params: WorkerParameters) : Worker(context, params) {

    @SuppressLint("MissingPermission")
    override fun doWork(): Result {
        val ctx = applicationContext
        val file = File(ctx.filesDir, "data.json")
        if (!file.exists()) return Result.success()
        val data = try {
            Serialization.fromJson(file.readText())
        } catch (e: Exception) {
            return Result.success()
        }
        if (!data.settings.reminders || !Reminders.hasPermission(ctx)) return Result.success()

        val today = todayDate()
        val monday = today.dayOfWeek == DayOfWeek.MONDAY
        var tasks = 0
        var overdue = 0
        var items = 0
        for (a in Logic.attention(data, today, taskWindowDays = 7, itemWindowDays = 30)) {
            when (a) {
                is TaskAttention -> {
                    // Forfaldne opgaver nævnes om mandagen, kommende opgaver 7, 1 og 0 dage før.
                    if (a.days < 0) {
                        if (monday) overdue++
                    } else if (a.days == 7 || a.days == 1 || a.days == 0) {
                        tasks++
                    }
                }
                is ItemAttention -> {
                    if (a.days == 30 || a.days == 7 || a.days == 0 || (a.days < 0 && monday && a.days > -30)) items++
                }
            }
        }
        if (tasks + overdue + items == 0) return Result.success()

        val parts = ArrayList<String>()
        if (overdue > 0) parts.add(if (overdue == 1) tr("1 opgave er over tid") else tr("{0} opgaver er over tid", overdue))
        if (tasks > 0) parts.add(if (tasks == 1) tr("1 opgave forfalder snart") else tr("{0} opgaver forfalder snart", tasks))
        if (items > 0) parts.add(if (items == 1) tr("1 garanti eller dokument udløber") else tr("{0} garantier eller dokumenter udløber", items))

        Reminders.ensureChannel(ctx)
        val open = PendingIntent.getActivity(
            ctx, 0, (ctx.packageManager.getLaunchIntentForPackage(ctx.packageName) ?: Intent()),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(ctx, Reminders.CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Husmappen")
            .setContentText(parts.joinToString(" · "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(parts.joinToString("\n")))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(1, n)
        return Result.success()
    }
}
