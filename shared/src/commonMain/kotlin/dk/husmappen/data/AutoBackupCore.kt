package dk.husmappen.data

import dk.husmappen.core.BackupSchedule
import dk.husmappen.core.MailAttachment
import dk.husmappen.core.Smtp
import dk.husmappen.core.SmtpConfig
import dk.husmappen.core.SmtpException
import dk.husmappen.core.SmtpSecurity
import dk.husmappen.core.nowMillis
import dk.husmappen.core.todayDate
import dk.husmappen.core.tr
import dk.husmappen.platform.MailSecret
import dk.husmappen.platform.SystemFileSystem

/** Fælles del af automatisk sikkerhedskopi på mail: selve afsendelsen. */
object AutoBackupCore {

    /** Er der sat en tidsplan op, og er det tid til at sende? */
    fun isDue(store: Store): Boolean {
        val s = store.data.settings
        val sched = BackupSchedule.fromCode(s.autoBackup)
        if (!sched.active || s.mailTo.isBlank() || s.smtpHost.isBlank()) return false
        return sched.isDue(s.lastAutoBackup, nowMillis())
    }

    /** Sender uanset tidsplanen. Returnerer fejltekst eller null. Skal ikke køres på hovedtråden. */
    fun sendNow(store: Store): String? {
        val s = store.data.settings
        val password = MailSecret.load()
        if (s.mailTo.isBlank()) return tr("Skriv modtagerens mailadresse først.")
        if (s.smtpHost.isBlank()) return tr("Vælg mailudbyder eller skriv serveren først.")
        if (s.smtpUser.isNotBlank() && password.isNullOrEmpty()) return tr("Adgangskoden mangler.")
        if (dk.husmappen.core.Houses.pick(store.data, s.mailHouses).isEmpty()) return tr("Vælg mindst ét hus at sende.")
        val file = Backup.export(store, s.mailHouses)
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
            store.onMain { store.updateSettings { it.copy(lastAutoBackup = nowMillis(), autoBackupError = "", autoBackupErrorAt = 0L) } }
            null
        } catch (e: SmtpException) {
            val msg = e.message ?: tr("Ukendt fejl")
            store.onMain { store.updateSettings { it.copy(autoBackupError = msg, autoBackupErrorAt = nowMillis()) } }
            msg
        } catch (e: Exception) {
            val msg = tr("Sendingen mislykkedes ({0}).", e.message ?: e::class.simpleName ?: "ukendt")
            store.onMain { store.updateSettings { it.copy(autoBackupError = msg, autoBackupErrorAt = nowMillis()) } }
            msg
        } finally {
            try {
                SystemFileSystem.delete(file)
            } catch (e: Exception) {
            }
        }
    }
}
