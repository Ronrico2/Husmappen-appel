@file:OptIn(ExperimentalLayoutApi::class)

package dk.husmappen.ui

import dk.husmappen.core.plusDays
import dk.husmappen.core.todayDate
import dk.husmappen.core.tr

import dk.husmappen.platform.PlatformBackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dk.husmappen.core.Dates
import dk.husmappen.core.Logic
import dk.husmappen.core.Task
import dk.husmappen.core.newId
import dk.husmappen.data.Store
import kotlinx.datetime.LocalDate

private val IntervalChoices = listOf(0, 1, 3, 6, 12, 24)

@Composable
fun TaskEditScreen(store: Store, nav: Nav, route: Route.TaskEdit) {
    val existing = remember { route.id?.let { store.task(it) } }
    val taskId = remember { existing?.id ?: newId() }
    val today = todayDate()
    val c = MaterialTheme.colorScheme

    var title by remember { mutableStateOf(existing?.title ?: "") }
    var room by remember { mutableStateOf(existing?.room ?: route.room) }
    var interval by remember { mutableStateOf(existing?.intervalMonths ?: 12) }
    var due by remember { mutableStateOf<LocalDate?>(if (existing != null) existing.due else today.plusDays(14)) }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var showError by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    fun build(): Task = Task(
        id = taskId,
        title = title.trim(),
        room = room,
        intervalMonths = interval,
        due = due,
        notes = notes.trim(),
        done = existing?.done ?: false,
        history = existing?.history ?: emptyList(),
        created = existing?.created ?: 0L,
    )

    val initial = remember { build() }
    val dirty = build() != initial

    fun requestBack() {
        if (dirty) confirmDiscard = true else nav.pop()
    }

    fun save() {
        if (title.isBlank()) {
            showError = true
            return
        }
        store.saveTask(build())
        nav.pop()
    }

    PlatformBackHandler(enabled = true) { requestBack() }

    OverlayPage(
        title = if (existing == null) tr("Ny opgave") else tr("Opgave"),
        onBack = { requestBack() },
        actions = {
            if (existing != null) {
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, contentDescription = tr("Slet")) }
            }
            TextButton(onClick = { save() }) { Text(tr("Gem")) }
        },
    ) {
        HusField(
            value = title,
            onValueChange = {
                title = it
                if (it.isNotBlank()) showError = false
            },
            label = tr("Hvad skal gøres?"),
            isError = showError,
        )
        if (showError) {
            Text(tr("Skriv en titel for at gemme."), color = c.error, style = MaterialTheme.typography.bodySmall)
        }

        Text(tr("Hvor ofte?"), style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (m in IntervalChoices) {
                FilterChip(selected = interval == m, onClick = { interval = m }, label = { Text(Dates.intervalText(m)) })
            }
        }

        DateField(if (interval > 0) tr("Næste gang") else tr("Frist"), due, { due = it })

        Text(tr("Rum"), style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
        RoomChips(Logic.allRooms(store.data), room.ifBlank { null }, onSelect = { room = it ?: "" })

        HusField(value = notes, onValueChange = { notes = it }, label = tr("Noter"), minLines = 3)

        if (existing != null) {
            if (!existing.done) {
                Button(
                    onClick = {
                        val updated = Logic.completeTask(build(), today)
                        store.saveTask(updated)
                        nav.pop()
                        val message = if (updated.done) tr("Udført") else tr("Udført. Næste gang {0}", Dates.format(updated.due ?: today))
                        nav.say(message, tr("Fortryd")) { store.saveTask(existing) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.Check, contentDescription = null)
                    Text("  " + tr("Markér som udført"))
                }
            } else {
                OutlinedButton(
                    onClick = {
                        store.saveTask(build().copy(done = false))
                        nav.pop()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(tr("Genåbn opgaven")) }
            }

            if (existing.history.isNotEmpty()) {
                SectionLabel(tr("Historik"))
                HusCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        for (h in existing.history.reversed()) {
                            Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(tr("Udført {0}", Dates.format(h.date)), style = MaterialTheme.typography.bodyMedium)
                                if (h.note.isNotBlank()) {
                                    Text("  ·  ${h.note}", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmDiscard) {
        ConfirmDialog(
            title = tr("Kassér ændringer?"),
            text = tr("Det du har skrevet er ikke gemt."),
            confirmText = tr("Kassér"),
            destructive = true,
            onConfirm = {
                confirmDiscard = false
                nav.pop()
            },
            onDismiss = { confirmDiscard = false },
        )
    }
    if (confirmDelete && existing != null) {
        ConfirmDialog(
            title = tr("Slet opgaven?"),
            text = tr("\"{0}\" og dens historik fjernes.", existing.title),
            confirmText = tr("Slet"),
            destructive = true,
            onConfirm = {
                confirmDelete = false
                store.deleteTask(existing.id)
                nav.pop()
                nav.say(tr("Opgave slettet"), tr("Fortryd")) { store.saveTask(existing) }
            },
            onDismiss = { confirmDelete = false },
        )
    }
}
