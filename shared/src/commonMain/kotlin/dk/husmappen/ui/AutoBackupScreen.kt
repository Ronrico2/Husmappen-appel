package dk.husmappen.ui

import dk.husmappen.core.tr

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import dk.husmappen.core.BackupSchedule
import dk.husmappen.core.Dates
import dk.husmappen.core.SmtpSecurity
import dk.husmappen.data.AutoBackupCore
import dk.husmappen.platform.IoDispatcher
import dk.husmappen.platform.MailSecret
import dk.husmappen.platform.rescheduleAutoBackup
import dk.husmappen.data.Store
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class MailPreset(val id: String, val name: String, val host: String, val port: Int, val security: SmtpSecurity, val help: String)

private fun presets() = listOf(
    MailPreset(
        "gmail", "Gmail", "smtp.gmail.com", 465, SmtpSecurity.SSL,
        tr("Gmail kræver en app-adgangskode, ikke din almindelige kode. Slå totrinsbekræftelse til i din Google-konto, og opret en app-adgangskode på myaccount.google.com/apppasswords. Brug din fulde Gmail-adresse som brugernavn."),
    ),
    MailPreset(
        "icloud", "iCloud", "smtp.mail.me.com", 587, SmtpSecurity.STARTTLS,
        tr("iCloud kræver en app-specifik adgangskode, som du opretter på account.apple.com under Log ind og sikkerhed. Brug din iCloud-adresse som brugernavn."),
    ),
    MailPreset(
        "yahoo", "Yahoo", "smtp.mail.yahoo.com", 465, SmtpSecurity.SSL,
        tr("Yahoo kræver en app-adgangskode, som du opretter under kontosikkerhed i din Yahoo-konto."),
    ),
    MailPreset(
        "outlook", "Outlook", "smtp-mail.outlook.com", 587, SmtpSecurity.STARTTLS,
        tr("Microsoft har slået login med adgangskode fra for mange konti. Hvis det mislykkes, så brug Gmail eller en anden udbyder som afsender. Modtageren kan stadig være en Outlook-adresse."),
    ),
    MailPreset("other", tr("Andet"), "", 465, SmtpSecurity.SSL, tr("Skriv serveren, porten og krypteringen, som din mailudbyder oplyser for udgående post (SMTP).")),
)

@Composable
fun AutoBackupScreen(store: Store, nav: Nav) {
    val scope = rememberCoroutineScope()
    val s = store.data.settings
    val c = MaterialTheme.colorScheme

    var schedule by remember { mutableStateOf(BackupSchedule.fromCode(s.autoBackup)) }
    var mailTo by remember { mutableStateOf(s.mailTo) }
    var host by remember { mutableStateOf(s.smtpHost) }
    var port by remember { mutableStateOf(s.smtpPort.toString()) }
    var security by remember { mutableStateOf(SmtpSecurity.fromCode(s.smtpSecurity)) }
    var user by remember { mutableStateOf(s.smtpUser) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var presetName by remember {
        mutableStateOf(presets().firstOrNull { it.host.isNotEmpty() && it.host == s.smtpHost }?.id ?: if (s.smtpHost.isEmpty()) null else "other")
    }
    val hasPassword = MailSecret.has()
    val preset = presets().firstOrNull { it.id == presetName }

    /** Gemmer felterne. Returnerer en fejltekst, hvis noget mangler. */
    fun save(force: Boolean = false): String? {
        val portNum = port.trim().toIntOrNull()
        if (schedule.active || force) {
            if (!mailTo.contains('@')) return tr("Skriv den mailadresse sikkerhedskopien skal sendes til.")
            if (host.isBlank()) return tr("Vælg din mailudbyder.")
            if (portNum == null || portNum !in 1..65535) return tr("Porten skal være et tal.")
            if (user.isBlank()) return tr("Skriv brugernavnet (normalt din mailadresse).")
            if (password.isEmpty() && !MailSecret.has()) return tr("Skriv adgangskoden.")
        }
        if (password.isNotEmpty()) MailSecret.save(password)
        store.updateSettings {
            it.copy(
                autoBackup = schedule.code,
                mailTo = mailTo.trim(),
                smtpHost = host.trim(),
                smtpPort = portNum ?: 465,
                smtpSecurity = security.code,
                smtpUser = user.trim(),
            )
        }
        password = ""
        if (!force) rescheduleAutoBackup(store)
        return null
    }

    OverlayPage(title = tr("Automatisk sikkerhedskopi"), onBack = { nav.pop() }) {
        Text(
            tr("Husmappen kan sende hele mappen som en ZIP-fil på mail efter en fast tidsplan. Det sker i baggrunden, uden at du skal trykke på noget."),
            style = MaterialTheme.typography.bodyMedium,
            color = c.onSurfaceVariant,
        )

        if (dk.husmappen.core.Houses.all(store.data).size > 1) {
            SectionLabel(tr("Hvilke huse"))
            HousePicker(store, s.mailHouses) { sel -> store.updateSettings { it.copy(mailHouses = sel) } }
        }

        SectionLabel(tr("Hvor ofte"))
        HusCard(Modifier.fillMaxWidth()) {
            BackupSchedule.values().forEach { opt ->
                Row(
                    Modifier.fillMaxWidth().clickable { schedule = opt }.padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = schedule == opt, onClick = { schedule = opt })
                    Text(opt.label, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }

        SectionLabel(tr("Mail"))
        HusField(mailTo, { mailTo = it }, tr("Send sikkerhedskopien til"), keyboardType = KeyboardType.Email)

        Text(tr("Udbyder"), style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            presets().forEach { p ->
                FilterChip(
                    selected = presetName == p.id,
                    onClick = {
                        presetName = p.id
                        if (p.host.isNotEmpty()) {
                            host = p.host
                            port = p.port.toString()
                            security = p.security
                        }
                    },
                    label = { Text(p.name) },
                )
            }
        }
        if (preset != null) {
            Text(preset.help, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }

        if (presetName == "other") {
            HusField(host, { host = it }, "Server (SMTP)", keyboardType = KeyboardType.Uri)
            HusField(port, { port = it.filter { ch -> ch.isDigit() } }, "Port", keyboardType = KeyboardType.Number)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(SmtpSecurity.SSL, SmtpSecurity.STARTTLS).forEach { sec ->
                    FilterChip(selected = security == sec, onClick = { security = sec }, label = { Text(sec.label) })
                }
            }
        }

        HusField(user, { user = it }, tr("Brugernavn (din mailadresse)"), keyboardType = KeyboardType.Email)
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(if (hasPassword) tr("Adgangskode (gemt – skriv kun for at ændre)") else tr("App-adgangskode")) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        )
        Text(
            tr("Adgangskoden gemmes krypteret på denne telefon. Den ligger ikke i sikkerhedskopien og deles aldrig med andre telefoner."),
            style = MaterialTheme.typography.bodySmall,
            color = c.onSurfaceVariant,
        )

        SectionLabel("Status")
        HusCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (s.lastAutoBackup > 0L) tr("Sidst sendt {0}", Dates.format(millisToDate(s.lastAutoBackup))) else tr("Endnu ikke sendt automatisk"),
                    style = MaterialTheme.typography.titleSmall,
                )
                if (s.autoBackupError.isNotBlank()) {
                    Text(
                        tr("Seneste fejl: {0}", s.autoBackupError),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.error,
                    )
                }
                if (result != null) Text(result!!, style = MaterialTheme.typography.bodyMedium)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                enabled = !busy,
                onClick = {
                    val err = save()
                    result = err ?: tr("Gemt.")
                    if (err == null) nav.say(tr("Gemt"))
                },
            ) { Text(tr("Gem")) }
            OutlinedButton(
                enabled = !busy,
                onClick = {
                    val err = save(force = true)
                    if (err != null) {
                        result = err
                    } else {
                        busy = true
                        result = tr("Sender …")
                        scope.launch {
                            val r = withContext(IoDispatcher) { AutoBackupCore.sendNow(store) }
                            busy = false
                            rescheduleAutoBackup(store)
                            result = r ?: tr("Sendt til {0}.", mailTo.trim())
                        }
                    }
                },
            ) { Text(tr("Send nu")) }
        }
        Text(
            tr("Mailen sendes fra din egen mailkonto. Filen indeholder posterne og bilagene i de valgte huse, så vælg en modtager du stoler på. Sendes kopien ikke (fx uden net), prøver appen igen senere."),
            style = MaterialTheme.typography.bodySmall,
            color = c.onSurfaceVariant,
        )
    }
}
