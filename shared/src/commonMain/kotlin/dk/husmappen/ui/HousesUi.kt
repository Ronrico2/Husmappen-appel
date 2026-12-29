@file:OptIn(ExperimentalMaterial3Api::class)

package dk.husmappen.ui

import androidx.compose.animation.core.InfiniteRepeatableSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import dk.husmappen.core.ALL_HOUSES
import dk.husmappen.core.House
import dk.husmappen.core.Houses
import dk.husmappen.core.todayDate
import dk.husmappen.core.tr
import dk.husmappen.data.Store
import dk.husmappen.platform.hasNotificationPermission
import dk.husmappen.platform.rememberNotificationPermissionRequest

/** Blinker mellem næsten væk og fuld styrke når [active]. Står stille hvis animationer er slået fra. */
@Composable
fun rememberBlink(active: Boolean): Float {
    val on = LocalAnimations.current
    if (!active || !on) return 1f
    val transition = rememberInfiniteTransition(label = "blink")
    val value by transition.animateFloat(
        initialValue = 0.15f,
        targetValue = 1f,
        animationSpec = InfiniteRepeatableSpec(tween(650, easing = LinearEasing), RepeatMode.Reverse),
        label = "blinkValue",
    )
    return value
}

/** Hvor mange ting der venter i de andre huse. */
fun waitingInOtherHouses(store: Store): Int {
    val d = store.data
    if (d.others.isEmpty()) return 0
    val today = todayDate()
    return d.others.sumOf { Houses.waiting(it, today) }
}

/** Lille rød prik, der blinker når [blink]. */
@Composable
fun BlinkDot(blink: Boolean, modifier: Modifier = Modifier) {
    val a = rememberBlink(blink)
    Box(
        modifier
            .size(10.dp)
            .alpha(a)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.error),
    )
}

@Composable
private fun WaitingBadge(count: Int, blink: Boolean) {
    val a = rememberBlink(blink)
    Box(
        Modifier
            .alpha(a)
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.error)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            tr("{0} venter", count),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onError,
        )
    }
}

/** Dialog til at oprette eller rette et hus. */
@Composable
fun HouseDialog(
    title: String,
    initialName: String,
    initialAddress: String,
    confirmText: String,
    onSave: (name: String, address: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var address by remember { mutableStateOf(initialAddress) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HusField(value = name, onValueChange = { name = it }, label = tr("Hvad hedder huset?"))
                HusField(value = address, onValueChange = { address = it }, label = tr("Husets adresse (valgfrit)"))
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name.trim(), address.trim()) }, enabled = name.isNotBlank() || address.isNotBlank()) { Text(confirmText) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Annuller")) } },
    )
}

/** Ark på forsiden hvor man skifter hus. Huse med noget der venter blinker. */
@Composable
fun HouseSwitcherSheet(store: Store, nav: Nav, onDismiss: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val data = store.data
    val today = todayDate()
    val houses = Houses.all(data)
    var adding by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
    ) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 28.dp).navigationBarsPadding()) {
            Text(tr("Mine huse"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 8.dp))
            houses.forEach { h ->
                val active = h.id == data.houseId
                val waiting = Houses.waiting(h, today)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            if (!active) {
                                store.switchHouse(h.id)
                                nav.folderRoom = null
                            }
                            onDismiss()
                        }
                        .padding(vertical = 12.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Home, contentDescription = null, tint = if (active) c.primary else c.onSurfaceVariant)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(Houses.label(h), style = MaterialTheme.typography.titleMedium)
                        if (h.address.isNotBlank() && h.name.isNotBlank()) {
                            Text(h.address, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                        }
                    }
                    if (waiting > 0) WaitingBadge(waiting, blink = !active)
                    if (active) {
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.Outlined.Check, contentDescription = tr("Valgt"), tint = c.primary)
                    }
                }
            }
            Spacer(Modifier.size(8.dp))
            OutlinedButton(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr("Tilføj hus"))
            }
            TextButton(onClick = { onDismiss(); nav.push(Route.Houses) }, modifier = Modifier.fillMaxWidth()) {
                Text(tr("Redigér huse og beskeder"))
            }
        }
    }

    if (adding) {
        HouseDialog(
            title = tr("Tilføj hus"),
            initialName = "",
            initialAddress = "",
            confirmText = tr("Tilføj"),
            onSave = { name, address ->
                adding = false
                store.addHouse(name, address)
                nav.folderRoom = null
                nav.say(tr("Huset er tilføjet. Du ser nu \"{0}\"", name.ifBlank { address }))
                onDismiss()
            },
            onDismiss = { adding = false },
        )
    }
}

/** Skærm under Mere: redigér, tilføj og fjern huse, og slå besked om andre huse til. */
@Composable
fun HousesScreen(store: Store, nav: Nav) {
    val c = MaterialTheme.colorScheme
    val data = store.data
    val today = todayDate()
    val houses = Houses.all(data)
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<House?>(null) }
    var removing by remember { mutableStateOf<House?>(null) }

    val requestNotifications = rememberNotificationPermissionRequest { granted ->
        if (!granted) nav.say(tr("Notifikationer er slået fra for appen i telefonens indstillinger"))
    }

    OverlayPage(title = tr("Mine huse"), onBack = { nav.pop() }) {
        Text(
            tr("Hvert hus har sine egne poster, rum og opgaver. Tema, sprog og mailopsætning er fælles. På forsiden skifter du hus ved at trykke på husets navn."),
            style = MaterialTheme.typography.bodyMedium,
            color = c.onSurfaceVariant,
        )
        HusCard(Modifier.fillMaxWidth()) {
            Column {
                houses.forEachIndexed { index, h ->
                    if (index > 0) HorizontalDivider(color = c.outlineVariant, modifier = Modifier.padding(horizontal = 16.dp))
                    val active = h.id == data.houseId
                    val waiting = Houses.waiting(h, today)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { if (!active) store.switchHouse(h.id) }
                            .padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Home, contentDescription = null, tint = if (active) c.primary else c.onSurfaceVariant)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(Houses.label(h), style = MaterialTheme.typography.titleSmall)
                            Text(
                                (if (h.address.isNotBlank() && h.name.isNotBlank()) h.address + " · " else "") +
                                    tr("{0} poster", h.items.size) + " · " + tr("{0} opgaver", h.tasks.size) +
                                    (if (active) " · " + tr("valgt") else ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = c.onSurfaceVariant,
                            )
                        }
                        if (waiting > 0) WaitingBadge(waiting, blink = !active)
                        IconButton(onClick = { editing = h }) { Icon(Icons.Outlined.Edit, contentDescription = tr("Redigér")) }
                        if (houses.size > 1) {
                            IconButton(onClick = { removing = h }) { Icon(Icons.Outlined.Delete, contentDescription = tr("Fjern")) }
                        }
                    }
                }
            }
        }
        OutlinedButton(onClick = { adding = true }) {
            Icon(Icons.Outlined.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(tr("Tilføj hus"))
        }

        if (houses.size > 1) {
            SectionLabel(tr("Beskeder"))
            HusCard(Modifier.fillMaxWidth()) {
                SwitchRow(
                    title = tr("Besked om opgaver i andre huse"),
                    subtitle = tr("Du får en besked om morgenen, når en opgave eller garanti i et andet hus nærmer sig, også mens du ser et andet hus."),
                    checked = data.settings.notifyOtherHouses && data.settings.reminders,
                    onChange = { on ->
                        store.updateSettings { it.copy(notifyOtherHouses = on, reminders = if (on) true else it.reminders) }
                        if (on && !hasNotificationPermission()) requestNotifications()
                    },
                )
            }
        }
    }

    if (adding) {
        HouseDialog(
            title = tr("Tilføj hus"),
            initialName = "",
            initialAddress = "",
            confirmText = tr("Tilføj"),
            onSave = { name, address ->
                adding = false
                store.addHouse(name, address)
                nav.folderRoom = null
            },
            onDismiss = { adding = false },
        )
    }
    val edit = editing
    if (edit != null) {
        HouseDialog(
            title = tr("Redigér hus"),
            initialName = edit.name,
            initialAddress = edit.address,
            confirmText = tr("Gem"),
            onSave = { name, address ->
                editing = null
                store.editHouse(edit.id, name, address)
            },
            onDismiss = { editing = null },
        )
    }
    val del = removing
    if (del != null) {
        ConfirmDialog(
            title = tr("Fjern huset?"),
            text = tr("\"{0}\" fjernes med alle sine poster, opgaver og bilag. Det kan ikke fortrydes. Tag en sikkerhedskopi først, hvis du er i tvivl.", Houses.label(del)),
            confirmText = tr("Fjern"),
            destructive = true,
            onConfirm = {
                removing = null
                store.removeHouse(del.id)
                nav.folderRoom = null
            },
            onDismiss = { removing = null },
        )
    }
}

/**
 * Vælg ét, flere eller alle huse. [selection] er enten [ALL_HOUSES] eller en liste af husets id.
 * Vises kun når der er mere end ét hus.
 */
@Composable
fun HousePicker(store: Store, selection: List<String>, onChange: (List<String>) -> Unit) {
    val c = MaterialTheme.colorScheme
    val houses = Houses.all(store.data)
    if (houses.size < 2) return
    val all = ALL_HOUSES in selection
    val ids = houses.map { it.id }

    fun toggle(id: String) {
        val current = if (all) ids else selection.filter { it in ids }
        val next = if (id in current) current - id else current + id
        onChange(if (next.size == ids.size) listOf(ALL_HOUSES) else next)
    }

    HusCard(Modifier.fillMaxWidth()) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable { onChange(listOf(ALL_HOUSES)) }.padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = all, onCheckedChange = { onChange(listOf(ALL_HOUSES)) })
                Text(tr("Alle huse"), style = MaterialTheme.typography.bodyLarge)
            }
            houses.forEach { h ->
                Row(
                    Modifier.fillMaxWidth().clickable { toggle(h.id) }.padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = all || h.id in selection, onCheckedChange = { toggle(h.id) })
                    Text(Houses.label(h), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
    if (!all && selection.none { it in ids }) {
        Text(tr("Vælg mindst ét hus."), style = MaterialTheme.typography.bodySmall, color = c.error)
    }
}

/** Husets navn foran en undertitel, men kun når der er flere huse, så man kan se hvilket hus man ser. */
fun houseTag(data: dk.husmappen.core.AppData): String =
    if (data.others.isEmpty()) "" else Houses.label(Houses.active(data)) + " · "
