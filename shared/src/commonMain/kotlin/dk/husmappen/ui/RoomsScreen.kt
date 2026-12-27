package dk.husmappen.ui

import dk.husmappen.core.tr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MeetingRoom
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dk.husmappen.core.Logic
import dk.husmappen.data.Store

@Composable
fun RoomsScreen(store: Store, nav: Nav) {
    val data = store.data
    val c = MaterialTheme.colorScheme
    val rooms = Logic.allRooms(data)
    var renaming by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }

    fun exists(name: String) = rooms.any { it.equals(name.trim(), ignoreCase = true) }

    OverlayPage(title = tr("Rum"), onBack = { nav.pop() }) {
        Text(
            tr("Rummene bruges til at sortere poster og opgaver. Tryk på et rum for at se dets poster."),
            style = MaterialTheme.typography.bodyMedium,
            color = c.onSurfaceVariant,
        )
        HusCard(Modifier.fillMaxWidth()) {
            Column {
                rooms.forEachIndexed { index, room ->
                    if (index > 0) HorizontalDivider(color = c.outlineVariant, modifier = Modifier.padding(horizontal = 16.dp))
                    val count = Logic.roomUseCount(data, room)
                    val inList = room in data.settings.rooms
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                nav.folderRoom = room
                                nav.tab = 2
                                nav.pop()
                            }
                            .padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.MeetingRoom, contentDescription = null, tint = c.onSurfaceVariant)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(tr(room), style = MaterialTheme.typography.titleSmall)
                            Text(
                                when (count) {
                                    0 -> tr("Ingen poster eller opgaver")
                                    1 -> tr("1 post eller opgave")
                                    else -> tr("{0} poster og opgaver", count)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = c.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { renaming = room }) { Icon(Icons.Outlined.Edit, contentDescription = tr("Omdøb")) }
                        if (count == 0 && inList) {
                            IconButton(onClick = { deleting = room }) { Icon(Icons.Outlined.Delete, contentDescription = tr("Fjern")) }
                        }
                    }
                }
            }
        }
        OutlinedButton(onClick = { adding = true }) {
            Icon(Icons.Outlined.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(tr("Nyt rum"))
        }
    }

    val rename = renaming
    if (rename != null) {
        TextPromptDialog(
            title = tr("Omdøb rum"),
            label = tr("Navn"),
            initial = tr(rename),
            confirmText = tr("Gem"),
            onSave = { name ->
                renaming = null
                if (name != rename && exists(name)) {
                    nav.say(tr("Der findes allerede et rum med det navn"))
                } else {
                    store.transform { Logic.renameRoom(it, rename, name) }
                    if (nav.folderRoom == rename) nav.folderRoom = name
                }
            },
            onDismiss = { renaming = null },
        )
    }
    if (adding) {
        TextPromptDialog(
            title = tr("Nyt rum"),
            label = tr("Navn"),
            initial = "",
            confirmText = tr("Tilføj"),
            onSave = { name ->
                adding = false
                if (exists(name)) nav.say(tr("Der findes allerede et rum med det navn")) else store.transform { Logic.addRoom(it, name) }
            },
            onDismiss = { adding = false },
        )
    }
    val del = deleting
    if (del != null) {
        ConfirmDialog(
            title = tr("Fjern rummet?"),
            text = tr("\"{0}\" fjernes fra listen. Der er ingen poster eller opgaver i det.", del),
            confirmText = tr("Fjern"),
            destructive = true,
            onConfirm = {
                deleting = null
                store.transform { Logic.removeRoom(it, del) }
                if (nav.folderRoom == del) nav.folderRoom = null
            },
            onDismiss = { deleting = null },
        )
    }
}
