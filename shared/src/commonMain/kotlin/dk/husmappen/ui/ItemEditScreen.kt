@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package dk.husmappen.ui

import dk.husmappen.core.tr

import dk.husmappen.platform.PlatformBackHandler
import dk.husmappen.platform.rememberCameraCapture
import dk.husmappen.platform.rememberFilePicker
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dk.husmappen.core.Attachment
import dk.husmappen.core.Item
import dk.husmappen.core.ItemType
import dk.husmappen.core.KeyValue
import dk.husmappen.core.Logic
import dk.husmappen.core.Suggestions
import dk.husmappen.core.newId
import dk.husmappen.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

@Composable
fun ItemEditScreen(store: Store, nav: Nav, route: Route.ItemEdit) {
    val existing = remember { route.id?.let { store.item(it) } }
    val itemId = remember { existing?.id ?: newId() }
    val scope = rememberCoroutineScope()
    val c = MaterialTheme.colorScheme

    var type by remember { mutableStateOf(existing?.type ?: route.type) }
    var title by remember {
        mutableStateOf(existing?.title ?: route.preset.firstOrNull()?.name?.substringBeforeLast('.') ?: "")
    }
    var room by remember { mutableStateOf(existing?.room ?: route.room) }
    var supplier by remember { mutableStateOf(existing?.supplier ?: "") }
    var model by remember { mutableStateOf(existing?.model ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var purchased by remember { mutableStateOf<LocalDate?>(existing?.purchased) }
    var expires by remember { mutableStateOf<LocalDate?>(existing?.expires) }
    var values by remember { mutableStateOf(existing?.values ?: emptyList<KeyValue>()) }
    var attachments by remember { mutableStateOf(existing?.attachments ?: route.preset) }
    var showError by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }

    fun build(): Item = Item(
        id = itemId,
        type = type,
        title = title.trim(),
        room = room,
        notes = notes.trim(),
        supplier = if (type != ItemType.VAERDIER) supplier.trim() else "",
        model = if (type == ItemType.UDSTYR) model.trim() else "",
        purchased = if (type == ItemType.UDSTYR) purchased else null,
        expires = if (type.expiryLabel != null) expires else null,
        values = values.filter { it.key.isNotBlank() || it.value.isNotBlank() },
        attachments = attachments,
        created = existing?.created ?: 0L,
        updated = existing?.updated ?: 0L,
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
        val item = build()
        store.saveItem(item)
        if (existing == null) nav.replace(Route.ItemDetail(item.id)) else nav.pop()
    }

    PlatformBackHandler(enabled = true) { requestBack() }

    val launchPicker = rememberFilePicker { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val added = withContext(dk.husmappen.platform.IoDispatcher) { uris.mapNotNull { store.importAttachment(it) } }
                attachments = attachments + added
            }
        }
    }
    val launchCamera = rememberCameraCapture { path ->
        if (path != null) {
            scope.launch {
                val added = withContext(dk.husmappen.platform.IoDispatcher) { store.adoptCameraFile(path) }
                if (added != null) attachments = attachments + added
            }
        }
    }

    OverlayPage(
        title = if (existing == null) tr("Ny post") else tr("Rediger post"),
        onBack = { requestBack() },
        actions = { TextButton(onClick = { save() }) { Text(tr("Gem")) } },
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (t in ItemType.values()) {
                FilterChip(
                    selected = type == t,
                    onClick = { type = t },
                    label = { Text(t.label) },
                    leadingIcon = { Icon(typeIcon(t), contentDescription = null, modifier = Modifier.size(18.dp)) },
                )
            }
        }

        HusField(
            value = title,
            onValueChange = {
                title = it
                if (it.isNotBlank()) showError = false
            },
            label = when (type) {
                ItemType.DOKUMENT -> tr("Titel, fx Husforsikring")
                ItemType.UDSTYR -> tr("Navn, fx Opvaskemaskine")
                ItemType.VAERDIER -> tr("Titel, fx Gulvvarme – indregulering")
            },
            isError = showError,
        )
        if (showError) {
            Text(tr("Skriv en titel for at gemme."), color = c.error, style = MaterialTheme.typography.bodySmall)
        }

        if (type == ItemType.VAERDIER && values.isEmpty()) {
            Text(tr("Start fra en skabelon"), style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (t in Suggestions.valueTemplates) {
                    AssistChip(
                        onClick = {
                            if (title.isBlank()) title = tr(t.title)
                            if (room.isBlank()) room = t.room
                            values = t.keys.map { KeyValue(tr(it), "") }
                        },
                        label = { Text(tr(t.title)) },
                    )
                }
            }
        }

        Text(tr("Rum"), style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
        RoomChips(Logic.allRooms(store.data), room.ifBlank { null }, onSelect = { room = it ?: "" })

        if (type != ItemType.VAERDIER) {
            HusField(
                value = supplier,
                onValueChange = { supplier = it },
                label = if (type == ItemType.DOKUMENT) tr("Udsteder eller selskab") else tr("Forhandler eller leverandør"),
            )
        }
        if (type == ItemType.UDSTYR) {
            HusField(value = model, onValueChange = { model = it }, label = tr("Model eller serienummer"), capitalization = KeyboardCapitalization.None)
            DateField(tr("Købsdato"), purchased, { purchased = it })
        }
        type.expiryLabel?.let { label ->
            DateField(label, expires, { expires = it })
        }

        if (type == ItemType.VAERDIER || values.isNotEmpty()) {
            Text(tr("Værdier"), style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
            values.forEachIndexed { index, kv ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HusField(
                        value = kv.key,
                        onValueChange = { v -> values = values.mapIndexed { i, old -> if (i == index) old.copy(key = v) else old } },
                        label = tr("Navn"),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    HusField(
                        value = kv.value,
                        onValueChange = { v -> values = values.mapIndexed { i, old -> if (i == index) old.copy(value = v) else old } },
                        label = tr("Værdi"),
                        modifier = Modifier.weight(1f),
                        capitalization = KeyboardCapitalization.None,
                    )
                    IconButton(onClick = { values = values.filterIndexed { i, _ -> i != index } }) {
                        Icon(Icons.Outlined.Close, contentDescription = tr("Fjern række"))
                    }
                }
            }
            OutlinedButton(onClick = { values = values + KeyValue("", "") }) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("Tilføj værdi"))
            }
        }

        Text(tr("Bilag"), style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
        attachments.forEach { att ->
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (att.isImage) {
                    Thumb(store.fileFor(att), Modifier.size(48.dp))
                } else {
                    IconBadge(
                        if (att.isPdf) Icons.Outlined.PictureAsPdf else Icons.Outlined.AttachFile,
                        c.surfaceVariant, c.onSurfaceVariant, 48.dp,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(att.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                IconButton(onClick = { attachments = attachments.filter { it.id != att.id } }) {
                    Icon(Icons.Outlined.Close, contentDescription = tr("Fjern bilag"))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { launchPicker() }) {
                Icon(Icons.Outlined.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("Vælg fil"))
            }
            OutlinedButton(onClick = {
                launchCamera()
            }) {
                Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("Tag foto"))
            }
        }

        HusField(value = notes, onValueChange = { notes = it }, label = tr("Noter"), minLines = 3)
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
}
