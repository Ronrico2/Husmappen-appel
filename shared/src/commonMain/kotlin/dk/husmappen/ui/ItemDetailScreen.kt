package dk.husmappen.ui

import dk.husmappen.core.todayDate
import dk.husmappen.core.tr

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dk.husmappen.core.Attachment
import dk.husmappen.core.Dates
import dk.husmappen.core.Item
import dk.husmappen.data.Store
import kotlinx.datetime.LocalDate

@Composable
fun ItemDetailScreen(store: Store, nav: Nav, id: String) {
    val item = store.item(id)
    if (item == null) {
        OverlayPage(title = tr("Post"), onBack = { nav.pop() }) {
            Text(tr("Posten findes ikke længere."), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val clipboard = LocalClipboardManager.current
    val today = todayDate()
    val c = MaterialTheme.colorScheme
    var confirmDelete by remember { mutableStateOf(false) }

    OverlayPage(
        title = item.type.label,
        onBack = { nav.pop() },
        actions = {
            IconButton(onClick = { nav.push(Route.ItemEdit(item.id)) }) {
                Icon(Icons.Outlined.Edit, contentDescription = tr("Rediger"))
            }
            IconButton(onClick = { confirmDelete = true }) {
                Icon(Icons.Outlined.Delete, contentDescription = tr("Slet"))
            }
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            TypeBadge(item.type, 56.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(item.title, style = MaterialTheme.typography.headlineSmall)
                if (item.room.isNotBlank()) {
                    Text(tr(item.room), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                }
            }
        }

        val exp = item.expires
        val expLabel = item.type.expiryLabel
        if (exp != null && expLabel != null) {
            val days = Dates.daysBetween(today, exp)
            HusCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(expLabel, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                        Text(Dates.format(exp), style = MaterialTheme.typography.titleMedium)
                    }
                    StatusPill(Dates.expiryText(exp, today), days)
                }
            }
        }

        val info = buildList {
            if (item.supplier.isNotBlank()) add((if (item.type.name == "DOKUMENT") tr("Udsteder") else tr("Forhandler")) to item.supplier)
            if (item.model.isNotBlank()) add(tr("Model") to item.model)
            item.purchased?.let { add(tr("Købt") to Dates.format(it)) }
        }
        if (info.isNotEmpty()) {
            HusCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    info.forEachIndexed { index, (label, value) ->
                        if (index > 0) HorizontalDivider(color = c.outlineVariant)
                        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                            Text(label, Modifier.weight(0.4f), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                            Text(value, Modifier.weight(0.6f), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }

        if (item.values.isNotEmpty()) {
            SectionLabel(tr("Faste værdier"))
            HusCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 4.dp)) {
                    item.values.forEachIndexed { index, kv ->
                        if (index > 0) HorizontalDivider(color = c.outlineVariant, modifier = Modifier.padding(horizontal = 16.dp))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    clipboard.setText(AnnotatedString(kv.value))
                                    nav.say(tr("Kopieret: {0}", kv.value))
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(kv.key, Modifier.weight(0.5f), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                            Text(
                                kv.value.ifBlank { "–" },
                                Modifier.weight(0.5f),
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.End,
                            )
                        }
                    }
                }
            }
            Text(
                tr("Tryk på en værdi for at kopiere den."),
                style = MaterialTheme.typography.bodySmall,
                color = c.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp),
            )
        }

        if (item.attachments.isNotEmpty()) {
            SectionLabel(tr("Bilag"))
            HusCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 4.dp)) {
                    item.attachments.forEachIndexed { index, att ->
                        if (index > 0) HorizontalDivider(color = c.outlineVariant, modifier = Modifier.padding(horizontal = 16.dp))
                        AttachmentRow(store, att) {
                            val ok = dk.husmappen.platform.openFile(store.fileFor(att).toString(), att.mime)
                            if (!ok) nav.say(tr("Ingen app kan åbne den slags fil"))
                        }
                    }
                }
            }
        }

        if (item.notes.isNotBlank()) {
            SectionLabel(tr("Noter"))
            HusCard(Modifier.fillMaxWidth()) {
                Text(item.notes, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }

        if (item.updated > 0L) {
            Text(
                tr("Senest ændret {0}", Dates.format(millisToDate(item.updated))),
                style = MaterialTheme.typography.bodySmall,
                color = c.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp),
            )
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = tr("Slet posten?"),
            text = tr("\"{0}\" og dens bilag fjernes fra mappen.", item.title),
            confirmText = tr("Slet"),
            destructive = true,
            onConfirm = {
                confirmDelete = false
                store.deleteItem(item.id)
                nav.pop()
                nav.say(tr("Slettet"), tr("Fortryd")) { store.saveItem(item) }
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun AttachmentRow(store: Store, att: Attachment, onOpen: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (att.isImage) {
            Thumb(store.fileFor(att), Modifier.size(52.dp))
        } else {
            IconBadge(if (att.isPdf) Icons.Outlined.PictureAsPdf else Icons.Outlined.AttachFile, c.surfaceVariant, c.onSurfaceVariant, 52.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(att.name, style = MaterialTheme.typography.titleSmall, maxLines = 2)
            Text(
                when {
                    att.isPdf -> "PDF"
                    att.isImage -> tr("Billede")
                    else -> tr("Fil")
                },
                style = MaterialTheme.typography.bodySmall,
                color = c.onSurfaceVariant,
            )
        }
        IconButton(onClick = { dk.husmappen.platform.shareFile(store.fileFor(att).toString(), att.mime, att.name) }) {
            Icon(Icons.Outlined.Share, contentDescription = tr("Del"))
        }
    }
}
