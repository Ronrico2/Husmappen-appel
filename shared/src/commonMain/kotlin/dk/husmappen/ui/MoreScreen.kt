package dk.husmappen.ui

import dk.husmappen.core.todayDate
import dk.husmappen.core.tr

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MeetingRoom
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import dk.husmappen.core.Dates
import dk.husmappen.core.Logic
import dk.husmappen.data.Report
import dk.husmappen.data.Store
import dk.husmappen.platform.PlatformUri
import dk.husmappen.platform.hasBluetoothSync
import dk.husmappen.platform.hasMailBackup
import dk.husmappen.platform.hasNotificationPermission
import dk.husmappen.platform.rememberNotificationPermissionRequest
import dk.husmappen.platform.rememberRestorePicker
import dk.husmappen.platform.supportsDynamicColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

@Composable
fun MoreScreen(store: Store, nav: Nav, pad: PaddingValues) {
    val settings = store.data.settings
    val scope = rememberCoroutineScope()
    val c = MaterialTheme.colorScheme
    var editName by remember { mutableStateOf(false) }
    var editAddress by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<PlatformUri?>(null) }

    val requestNotifications = rememberNotificationPermissionRequest { granted ->
        if (!granted) nav.say(tr("Notifikationer er slået fra for appen i telefonens indstillinger"))
    }
    val launchRestorePicker = rememberRestorePicker { uri -> pendingRestore = uri }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = pad.calculateTopPadding() + 4.dp,
            bottom = pad.calculateBottomPadding() + 32.dp,
            start = 20.dp,
            end = 20.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { BigTitle(tr("Mere"), tr("Indstillinger og data")) }

        item { SectionLabel(tr("Udseende")) }
        item {
            HusCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Palette, contentDescription = null, tint = c.onSurfaceVariant)
                        Spacer(Modifier.width(12.dp))
                        Text(tr("Tema"), style = MaterialTheme.typography.titleSmall)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Neon", tr("Lys"), tr("System")).forEachIndexed { index, label ->
                            FilterChip(
                                selected = settings.theme == index,
                                onClick = { store.updateSettings { it.copy(theme = index) } },
                                label = { Text(label) },
                            )
                        }
                    }
                }
                SettingRow(
                    icon = Icons.Outlined.Language,
                    title = tr("Sprog"),
                    subtitle = dk.husmappen.core.T.languages.firstOrNull { it.code == settings.language }?.name ?: "Dansk",
                    onClick = { nav.push(Route.Language) },
                )
                SwitchRow(
                    title = tr("Animationer"),
                    subtitle = tr("Tæl-op, indskydende lister og glød"),
                    checked = settings.animations,
                    onChange = { on -> store.updateSettings { it.copy(animations = on) } },
                )
                if (supportsDynamicColor() && settings.theme != 0) {
                    SwitchRow(
                        title = tr("Brug telefonens farver"),
                        subtitle = tr("Følger din baggrund (Material You)"),
                        checked = settings.dynamicColor,
                        onChange = { on -> store.updateSettings { it.copy(dynamicColor = on) } },
                    )
                }
            }
        }

        item { SectionLabel(tr("Huset")) }
        item {
            HusCard(Modifier.fillMaxWidth()) {
                SettingRow(
                    icon = Icons.Outlined.Home,
                    title = tr("Mine huse"),
                    subtitle = dk.husmappen.core.Houses.all(store.data).let { hs ->
                        if (hs.size == 1) tr("Tilføj flere huse, fx et sommerhus") else hs.joinToString(", ") { dk.husmappen.core.Houses.label(it) }
                    },
                    onClick = { nav.push(Route.Houses) },
                )
                SettingRow(
                    icon = Icons.Outlined.Home,
                    title = tr("Husets navn"),
                    subtitle = settings.houseName.ifBlank { tr("Ikke angivet") },
                    onClick = { editName = true },
                )
                SettingRow(
                    icon = Icons.Outlined.Home,
                    title = tr("Adresse"),
                    subtitle = settings.address.ifBlank { tr("Ikke angivet") },
                    onClick = { editAddress = true },
                )
                SettingRow(
                    icon = Icons.Outlined.MeetingRoom,
                    title = tr("Rum"),
                    subtitle = tr("{0} rum", Logic.allRooms(store.data).size),
                    onClick = { nav.push(Route.Rooms) },
                )
                SettingRow(
                    icon = Icons.Outlined.Checklist,
                    title = tr("Foreslåede opgaver"),
                    subtitle = tr("Almindelig vedligeholdelse af et hus"),
                    onClick = { nav.push(Route.Suggestions) },
                )
            }
        }

        item { SectionLabel(tr("Påmindelser")) }
        item {
            HusCard(Modifier.fillMaxWidth()) {
                SwitchRow(
                    title = tr("Påmindelser om morgenen"),
                    subtitle = tr("Opgaver der forfalder og garantier der udløber"),
                    checked = settings.reminders,
                    onChange = { on ->
                        store.updateSettings { it.copy(reminders = on) }
                        if (on && !hasNotificationPermission()) requestNotifications()
                    },
                )
                if (store.data.others.isNotEmpty()) SwitchRow(
                    title = tr("Besked om opgaver i andre huse"),
                    subtitle = tr("Også når du ser et andet hus"),
                    checked = settings.notifyOtherHouses && settings.reminders,
                    onChange = { on ->
                        store.updateSettings { it.copy(notifyOtherHouses = on, reminders = if (on) true else it.reminders) }
                        if (on && !hasNotificationPermission()) requestNotifications()
                    },
                )
            }
        }

        item { SectionLabel(tr("Data")) }
        item {
            HusCard(Modifier.fillMaxWidth()) {
                SettingRow(
                    icon = Icons.Outlined.Backup,
                    title = tr("Send sikkerhedskopi"),
                    subtitle = (if (settings.lastBackup > 0L) tr("Sidst sendt {0}", Dates.format(millisToDate(settings.lastBackup))) else tr("Aldrig sendt")) +
                        " · " + tr("hele mappen som én fil via mail, Drive eller besked"),
                    onClick = {
                        scope.launch {
                            val file = withContext(dk.husmappen.platform.IoDispatcher) { dk.husmappen.data.Backup.export(store) }
                            store.updateSettings { it.copy(lastBackup = dk.husmappen.core.nowMillis()) }
                            dk.husmappen.platform.shareFile(file.toString(), "application/zip", tr("Husmappen sikkerhedskopi"))
                        }
                    },
                )
                if (hasMailBackup) SettingRow(
                    icon = Icons.Outlined.Email,
                    title = tr("Automatisk sikkerhedskopi på mail"),
                    subtitle = autoBackupSubtitle(settings),
                    onClick = { nav.push(Route.AutoBackup) },
                )
                if (hasBluetoothSync) SettingRow(
                    icon = Icons.Outlined.Sync,
                    title = tr("Synkroniser med anden telefon"),
                    subtitle = if (settings.lastSync > 0L) tr("Sidst {0} · via Bluetooth", Dates.format(millisToDate(settings.lastSync))) else tr("Via Bluetooth, uden internet"),
                    onClick = { nav.push(Route.Sync) },
                )
                SettingRow(
                    icon = Icons.Outlined.FileUpload,
                    title = tr("Gendan fra sikkerhedskopi"),
                    subtitle = tr("Erstatter alt i appen med indholdet af en kopi"),
                    onClick = { launchRestorePicker() },
                )
                SettingRow(
                    icon = Icons.Outlined.Description,
                    title = tr("PDF-rapport over huset"),
                    subtitle = tr("Til forsikring, salg eller håndværkere"),
                    onClick = {
                        scope.launch {
                            val file = withContext(dk.husmappen.platform.IoDispatcher) { Report.create(store.data, todayDate()) }
                            dk.husmappen.platform.shareFile(file.toString(), "application/pdf", tr("Husmappen rapport"))
                        }
                    },
                )
            }
        }

        item {
            Text(
                tr("Husmappen 1.0\nAlt gemmes på denne telefon. Appen har ingen konto og sender kun data, når du selv slår automatisk mail eller synkronisering til."),
                style = MaterialTheme.typography.bodySmall,
                color = c.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 8.dp),
            )
        }
    }

    if (editName) {
        TextPromptDialog(
            title = tr("Husets navn"),
            label = tr("Navn"),
            initial = settings.houseName,
            confirmText = tr("Gem"),
            onSave = { name ->
                store.updateSettings { it.copy(houseName = name) }
                editName = false
            },
            onDismiss = { editName = false },
        )
    }

    if (editAddress) {
        TextPromptDialog(
            title = tr("Adresse"),
            label = tr("Adresse"),
            initial = settings.address,
            confirmText = tr("Gem"),
            onSave = { value ->
                store.updateSettings { it.copy(address = value.trim()) }
                editAddress = false
            },
            onDismiss = { editAddress = false },
        )
    }

    val restoreUri = pendingRestore
    if (restoreUri != null) {
        ConfirmDialog(
            title = tr("Gendan sikkerhedskopi?"),
            text = tr("Alt det nuværende indhold i appen, også alle huse, erstattes af indholdet i sikkerhedskopien."),
            confirmText = tr("Gendan"),
            destructive = true,
            onConfirm = {
                pendingRestore = null
                scope.launch {
                    val error = withContext(dk.husmappen.platform.IoDispatcher) { dk.husmappen.data.Backup.restore(store, restoreUri) }
                    nav.say(error ?: tr("Sikkerhedskopien er gendannet"))
                }
            },
            onDismiss = { pendingRestore = null },
        )
    }
}

@Composable
fun SettingRow(icon: ImageVector, title: String, subtitle: String?, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = c.onSurfaceVariant)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = c.outline)
    }
}

@Composable
fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private fun autoBackupSubtitle(s: dk.husmappen.core.Settings): String {
    val sched = dk.husmappen.core.BackupSchedule.fromCode(s.autoBackup)
    if (!sched.active) return tr("Fra · send fast til din mail")
    val last = if (s.lastAutoBackup > 0L) " · " + tr("sidst {0}", Dates.format(millisToDate(s.lastAutoBackup))) else ""
    val err = if (s.autoBackupError.isNotBlank()) " · " + tr("fejl") else ""
    return sched.label + last + err
}
