package dk.husmappen.ui

import dk.husmappen.core.tr

import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dk.husmappen.core.Dates
import dk.husmappen.core.Item
import dk.husmappen.core.ItemType
import dk.husmappen.core.Task
import kotlinx.datetime.LocalDate

@Composable
fun ItemRow(item: Item, today: LocalDate, onClick: () -> Unit, modifier: Modifier = Modifier, index: Int = 0) {
    val exp = item.expires
    val days = if (exp != null && item.type.expiryLabel != null) Dates.daysBetween(today, exp) else null
    val accent = statusAccent(days) ?: typeAccent(item.type).copy(alpha = 0.55f)
    HusCard(modifier.fillMaxWidth().appear(index), onClick = onClick, accent = accent) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            TypeBadge(item.type)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val parts = buildList {
                    if (item.room.isNotBlank()) add(tr(item.room))
                    if (item.type == ItemType.VAERDIER && item.values.isNotEmpty()) add(tr("{0} værdier", item.values.size))
                    if (item.attachments.isNotEmpty()) add(tr("{0} bilag", item.attachments.size))
                }
                if (parts.isNotEmpty()) {
                    Text(
                        parts.joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (exp != null && days != null && days <= 60) {
                Spacer(Modifier.width(8.dp))
                StatusPill(Dates.expiryText(exp, today), days)
            }
        }
    }
}

@Composable
fun TaskRow(task: Task, today: LocalDate, onToggle: () -> Unit, onClick: () -> Unit, modifier: Modifier = Modifier, index: Int = 0) {
    val c = MaterialTheme.colorScheme
    val due = task.due
    val days = if (due != null && !task.done) Dates.daysBetween(today, due) else null
    val accent = statusAccent(days)
    // Fluebenet "springer" ind med et lille fjedrende udsving, når opgaven markeres som klaret.
    val check by animateFloatAsState(
        targetValue = if (task.done) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 380f),
        label = "check",
    )
    HusCard(modifier.fillMaxWidth().appear(index), onClick = onClick, accent = accent) {
        Row(Modifier.padding(start = 8.dp, end = 14.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onToggle),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(26.dp).border(2.dp, if (task.done) c.primary else c.outline, CircleShape))
                if (check > 0.01f) {
                    Box(
                        Modifier
                            .size(26.dp)
                            .graphicsLayer {
                                scaleX = check
                                scaleY = check
                                alpha = check.coerceIn(0f, 1f)
                            }
                            .clip(CircleShape)
                            .background(c.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.Check, contentDescription = tr("Genåbn"), tint = c.onPrimary, modifier = Modifier.size(16.dp))
                    }
                }
            }
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    task.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textDecoration = if (task.done) TextDecoration.LineThrough else TextDecoration.None,
                    color = if (task.done) c.onSurfaceVariant else c.onSurface,
                )
                val parts = buildList {
                    if (task.room.isNotBlank()) add(tr(task.room))
                    add(Dates.intervalText(task.intervalMonths))
                }
                Text(
                    parts.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (due != null && days != null) {
                Spacer(Modifier.width(8.dp))
                StatusPill(Dates.dueText(due, today), days)
            }
        }
    }
}
