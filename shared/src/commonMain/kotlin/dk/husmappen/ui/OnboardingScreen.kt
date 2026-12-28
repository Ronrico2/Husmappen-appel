package dk.husmappen.ui

import dk.husmappen.core.tr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import dk.husmappen.data.Store
import dk.husmappen.platform.hasNotificationPermission
import dk.husmappen.platform.rememberNotificationPermissionRequest

@Composable
fun OnboardingScreen(store: Store) {
    val c = MaterialTheme.colorScheme
    var houseName by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var reminders by remember { mutableStateOf(true) }
    val selection = rememberSelection(store)

    val requestNotifications = rememberNotificationPermissionRequest { }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        IconBadge(Icons.Outlined.Home, c.primary, c.onPrimary, 72.dp)
        Text(tr("Velkommen til Husmappen"), style = MaterialTheme.typography.headlineLarge)
        Text(
            tr("Samlet overblik over dokumenter, garantier, faste værdier og vedligeholdelse af dit hus."),
            style = MaterialTheme.typography.bodyLarge,
            color = c.onSurfaceVariant,
        )

        Feature(Icons.Outlined.Lock, tr("Alt bliver på din telefon"), tr("Ingen konto, ingen reklamer og intet abonnement."))
        Feature(Icons.Outlined.Backup, tr("Sikkerhedskopi når du vil"), tr("Gem hele mappen som én fil og gendan den på en ny telefon."))
        Feature(Icons.Outlined.Notifications, tr("Påmindelser om det vigtige"), tr("Få besked før en opgave forfalder eller en garanti udløber."))

        HusField(value = houseName, onValueChange = { houseName = it }, label = tr("Hvad hedder huset? (valgfrit)"))
        HusField(value = address, onValueChange = { address = it }, label = tr("Husets adresse (valgfrit)"))

        Text(tr("Opgaver du vil have påmindelser om"), style = MaterialTheme.typography.titleMedium)
        SuggestionPicker(selection)

        HusCard(Modifier.fillMaxWidth()) {
            SwitchRow(
                title = tr("Påmindelser om morgenen"),
                subtitle = tr("Kun når noget forfalder eller udløber"),
                checked = reminders,
                onChange = { on ->
                    reminders = on
                    if (on && !hasNotificationPermission()) requestNotifications()
                },
            )
        }

        Button(
            onClick = {
                store.addSuggested(selection.chosen())
                store.updateSettings { it.copy(onboarded = true, houseName = houseName.trim(), address = address.trim(), reminders = reminders) }
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(tr("Kom i gang")) }

        Spacer(Modifier.navigationBarsPadding().height(24.dp))
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, text: String) {
    val c = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconBadge(icon, c.primaryContainer, c.onPrimaryContainer, 44.dp)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
        }
    }
}
