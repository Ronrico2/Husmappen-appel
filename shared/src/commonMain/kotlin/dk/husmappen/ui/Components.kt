@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package dk.husmappen.ui

import dk.husmappen.core.todayDate
import dk.husmappen.core.tr

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Kitchen
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dk.husmappen.core.Dates
import okio.Path
import dk.husmappen.core.ItemType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

// ------------------------------------------------------------------ små hjælpere

fun millisToDate(ms: Long): LocalDate = dk.husmappen.core.millisToLocalDate(ms)

fun typeIcon(type: ItemType): ImageVector = when (type) {
    ItemType.DOKUMENT -> Icons.Outlined.Description
    ItemType.UDSTYR -> Icons.Outlined.Kitchen
    ItemType.VAERDIER -> Icons.Outlined.Tune
}

// ------------------------------------------------------------------ kort og mærker

@Composable
fun HusCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    container: Color = MaterialTheme.colorScheme.surface,
    border: Boolean = true,
    accent: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val dark = isDarkUi()
    val stroke = when {
        !border -> null
        accent != null -> BorderStroke(1.dp, accent.copy(alpha = if (dark) 0.6f else 0.5f))
        else -> BorderStroke(1.dp, c.outlineVariant)
    }
    if (onClick != null) {
        val source = remember { MutableInteractionSource() }
        val scale = rememberPressScale(source)
        Surface(
            onClick = onClick,
            modifier = modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
            shape = RoundedCornerShape(24.dp),
            color = container,
            border = stroke,
            interactionSource = source,
        ) { Column(content = content) }
    } else {
        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(24.dp),
            color = container,
            border = stroke,
        ) { Column(content = content) }
    }
}

@Composable
fun Pill(text: String, container: Color, content: Color, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(50), color = container, contentColor = content) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
        )
    }
}

/** Mærke efter hvor presset en frist er. 'days' er dage til fristen (negativ = overskredet). */
@Composable
fun StatusPill(text: String, days: Int, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    if (!isDarkUi()) {
        val (bg, fg) = when {
            days < 0 -> c.errorContainer to c.onErrorContainer
            days <= 14 -> c.secondaryContainer to c.onSecondaryContainer
            else -> c.surfaceVariant to c.onSurfaceVariant
        }
        Pill(text, bg, fg, modifier)
        return
    }
    val accent = when {
        days < 0 -> c.error
        days <= 14 -> c.secondary
        else -> c.primary
    }
    val pulse = rememberPulse(days < 0)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = accent.copy(alpha = 0.12f),
        contentColor = accent,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.3f + 0.5f * pulse)),
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
        )
    }
}

@Composable
fun IconBadge(icon: ImageVector, container: Color, content: Color, size: Dp = 44.dp, glow: Boolean = true) {
    val dark = isDarkUi()
    Box(
        modifier = Modifier
            .size(size)
            .then(if (dark && glow) Modifier.glowBehind(content, alpha = 0.32f) else Modifier)
            .clip(CircleShape)
            .background(container),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
fun TypeBadge(type: ItemType, size: Dp = 44.dp) {
    val (bg, fg) = typeColors(type)
    IconBadge(typeIcon(type), bg, fg, size)
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    if (isDarkUi()) {
        Text(
            text.uppercase(),
            modifier = modifier.padding(start = 4.dp, top = 10.dp, bottom = 2.dp),
            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.2.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        Text(
            text,
            modifier = modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        IconBadge(icon, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, 72.dp)
        Spacer(Modifier.size(6.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (action != null) {
            Spacer(Modifier.size(6.dp))
            action()
        }
    }
}

// ------------------------------------------------------------------ overskrifter

@Composable
fun BigTitle(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Column(modifier.padding(start = 4.dp, top = 12.dp, bottom = 4.dp)) {
        val base = MaterialTheme.typography.headlineLarge
        val style = if (isDarkUi()) {
            base.copy(brush = Brush.linearGradient(listOf(Neon.Cyan, Neon.Violet)), fontSize = 36.sp)
        } else {
            base
        }
        Text(title, style = style)
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ScreenHeader(title: String, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Tilbage"))
            }
        } else {
            Spacer(Modifier.width(12.dp))
        }
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        actions()
    }
}

// ------------------------------------------------------------------ felter

@Composable
fun HusField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    minLines: Int = 1,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    isError: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = minLines == 1,
        minLines = minLines,
        shape = RoundedCornerShape(16.dp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, capitalization = capitalization),
        isError = isError,
    )
}

@Composable
fun DateField(label: String, date: LocalDate?, onChange: (LocalDate?) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = { open = true },
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, c.outline),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Event, contentDescription = null, tint = c.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
                Text(
                    if (date != null) Dates.format(date) else tr("Vælg dato"),
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (date != null) c.onSurface else c.onSurfaceVariant,
                )
            }
            if (date != null) {
                IconButton(onClick = { onChange(null) }) { Icon(Icons.Outlined.Close, contentDescription = tr("Fjern dato")) }
            } else {
                Spacer(Modifier.width(12.dp))
            }
        }
    }
    if (open) {
        val state = rememberDatePickerState(initialSelectedDateMillis = Dates.toPickerMillis(date ?: todayDate()))
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(Dates.fromPickerMillis(it)) }
                    open = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text(tr("Annuller")) } },
        ) {
            DatePicker(state = state)
        }
    }
}

/** Rækken af rum der kan scrolles sidelæns. Tryk på det valgte rum igen for at fjerne valget. */
@Composable
fun RoomChips(rooms: List<String>, selected: String?, onSelect: (String?) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (room in rooms) {
            FilterChip(
                selected = room == selected,
                onClick = { onSelect(if (room == selected) null else room) },
                label = { Text(tr(room)) },
            )
        }
    }
}

// ------------------------------------------------------------------ dialoger

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmText, color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Annuller")) } },
    )
}

@Composable
fun TextPromptDialog(title: String, label: String, initial: String, confirmText: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { HusField(value = text, onValueChange = { text = it }, label = label) },
        confirmButton = {
            TextButton(onClick = { if (text.isNotBlank()) onSave(text.trim()) }, enabled = text.isNotBlank()) { Text(confirmText) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Annuller")) } },
    )
}

// ------------------------------------------------------------------ miniaturer

/** Henter et lille billede til en billedfil uden at blokere skærmen. */
@Composable
fun rememberThumb(file: Path): ImageBitmap? {
    val state = produceState<ImageBitmap?>(null, file.toString()) {
        value = withContext(dk.husmappen.platform.IoDispatcher) {
            try {
                dk.husmappen.platform.decodeThumb(file.toString())
            } catch (e: Exception) {
                null
            }
        }
    }
    return state.value
}

@Composable
fun Thumb(file: Path, modifier: Modifier = Modifier) {
    val bmp = rememberThumb(file)
    Box(
        modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}
