package dk.husmappen.ui

import dk.husmappen.core.plusMonths
import dk.husmappen.core.todayDate
import dk.husmappen.core.tr

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dk.husmappen.core.AppData
import dk.husmappen.core.Attention
import dk.husmappen.core.Dates
import dk.husmappen.core.ItemAttention
import dk.husmappen.core.ItemType
import dk.husmappen.core.Logic
import dk.husmappen.core.TaskAttention
import dk.husmappen.data.Store
import kotlinx.datetime.LocalDate
import dk.husmappen.core.YearMonthKey
import dk.husmappen.core.currentHour
import dk.husmappen.core.platformMonthName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(store: Store, nav: Nav, pad: PaddingValues) {
    val data = store.data
    val today = todayDate()
    val attention = remember(data, today) { Logic.attention(data, today) }
    val recent = remember(data) { Logic.recent(data.items, 4) }
    val counts = remember(data, today) { dueCounts(data, today) }
    val empty = data.items.isEmpty() && data.tasks.isEmpty()
    val houseName = data.settings.houseName
    val address = data.settings.address
    val shown = attention.take(5)
    var switching by remember { mutableStateOf(false) }
    val otherWaiting = remember(data, today) { waitingInOtherHouses(store) }

    LazyColumn(
        contentPadding = PaddingValues(
            top = pad.calculateTopPadding() + 8.dp,
            bottom = pad.calculateBottomPadding() + 96.dp,
            start = 20.dp,
            end = 20.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            HeroCard(
                title = if (houseName.isBlank()) "Husmappen" else houseName,
                subtitle = if (address.isBlank()) Dates.greeting(currentHour()) + " · " + Dates.format(today) else address + "\n" + Dates.greeting(currentHour()) + " · " + Dates.format(today),
                waiting = attention.size,
                items = data.items.size,
                rooms = Logic.allRooms(data).size,
                showStats = !empty,
                onSwitch = { switching = true },
                otherWaiting = otherWaiting,
            )
        }

        if (empty) {
            item { WelcomeCard(nav, Modifier.appear(1)) }
        } else if (attention.isEmpty()) {
            item { AllGoodCard(Modifier.appear(1)) }
        } else {
            item { SectionLabel(tr("Kræver opmærksomhed")) }
            itemsIndexed(shown, key = { _, a -> attentionKey(a) }) { i, a ->
                AttentionCard(a, today, nav, i + 1)
            }
            if (attention.size > shown.size) {
                item {
                    TextButton(onClick = { nav.tab = 1 }) { Text(tr("Se alle {0}", attention.size)) }
                }
            }
        }

        val lastAnyBackup = maxOf(data.settings.lastBackup, data.settings.lastAutoBackup)
        val needsBackup = data.items.isNotEmpty() &&
            (lastAnyBackup == 0L || dk.husmappen.core.nowMillis() - lastAnyBackup > 30L * 24 * 60 * 60 * 1000)
        if (needsBackup) {
            item { BackupCard(store, Modifier.appear(2)) }
        }

        if (counts.sum() > 0) {
            item { SectionLabel(tr("Næste 12 måneder")) }
            item { DueChart(counts) }
        }

        item { SectionLabel(tr("Opret")) }
        item { QuickAdd(nav) }

        if (recent.isNotEmpty()) {
            item { SectionLabel(tr("Senest ændret")) }
            itemsIndexed(recent, key = { _, it -> it.id }) { i, item ->
                ItemRow(item, today, onClick = { nav.push(Route.ItemDetail(item.id)) }, index = i)
            }
        }
    }

    if (switching) HouseSwitcherSheet(store, nav) { switching = false }
}


private fun attentionKey(a: Attention): String = when (a) {
    is TaskAttention -> "att-t-" + a.task.id
    is ItemAttention -> "att-i-" + a.item.id
}

// ------------------------------------------------------------------ sikkerhedskopi

@Composable
private fun BackupCard(store: Store, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val never = store.data.settings.lastBackup == 0L
    HusCard(modifier.fillMaxWidth(), accent = c.secondary) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Outlined.Backup, if (isDarkUi()) c.surfaceContainerHigh else c.secondaryContainer, if (isDarkUi()) c.secondary else c.onSecondaryContainer, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (never) tr("Send en sikkerhedskopi") else tr("Tid til ny sikkerhedskopi"),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    tr("Send mappen til dig selv, så kan den gendannes, hvis telefonen går tabt."),
                    style = MaterialTheme.typography.bodySmall,
                    color = c.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = {
                scope.launch {
                    val file = withContext(dk.husmappen.platform.IoDispatcher) { dk.husmappen.data.Backup.export(store) }
                    store.updateSettings { it.copy(lastBackup = dk.husmappen.core.nowMillis()) }
                    dk.husmappen.platform.shareFile(file.toString(), "application/zip", tr("Husmappen sikkerhedskopi"))
                }
            }) { Text(tr("Send")) }
        }
    }
}

// ------------------------------------------------------------------ hero

@Composable
private fun HeroCard(title: String, subtitle: String, waiting: Int, items: Int, rooms: Int, showStats: Boolean, onSwitch: () -> Unit, otherWaiting: Int) {
    val c = MaterialTheme.colorScheme
    val dark = isDarkUi()
    val shape = RoundedCornerShape(28.dp)
    val background = if (dark) {
        Brush.linearGradient(listOf(Color(0xFF12204A), Color(0xFF1A1440)))
    } else {
        Brush.linearGradient(listOf(c.primaryContainer, c.primaryContainer))
    }
    Column(
        Modifier
            .fillMaxWidth()
            .appear(0)
            .clip(shape)
            .background(background)
            .border(1.dp, if (dark) Color(0xFF2B4A8F) else c.outlineVariant, shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onSwitch), verticalAlignment = Alignment.CenterVertically) {
            BigTitle(title, subtitle, Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = tr("Skift hus"), tint = c.primary)
            if (otherWaiting > 0) {
                Spacer(Modifier.width(6.dp))
                BlinkDot(blink = true)
            }
        }
        if (showStats) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Kpi(tr("venter"), waiting, if (waiting > 0) c.error else c.primary, Modifier.weight(1f))
                Kpi(tr("poster"), items, c.primary, Modifier.weight(1f))
                Kpi(tr("rum"), rooms, c.secondary, Modifier.weight(1f))
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun Kpi(label: String, value: Int, accent: Color, modifier: Modifier) {
    val shown = animatedInt(value)
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = if (isDarkUi()) 0.75f else 0.7f))
            .border(1.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(shown.toString(), style = MaterialTheme.typography.headlineSmall.copy(fontSize = 26.sp), color = accent)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ------------------------------------------------------------------ kort

@Composable
private fun WelcomeCard(nav: Nav, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    HusCard(modifier.fillMaxWidth(), container = c.primaryContainer, accent = c.primary) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            IconBadge(Icons.Outlined.Home, c.surface, c.primary, 48.dp)
            Text(
                tr("Samle alt om huset ét sted"),
                style = MaterialTheme.typography.titleLarge,
                color = c.onPrimaryContainer,
            )
            Text(
                tr("Start med et dokument, en garanti eller dine indreguleringer. Husmappen minder dig om det, der skal vedligeholdes."),
                style = MaterialTheme.typography.bodyMedium,
                color = c.onPrimaryContainer,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { nav.push(Route.Suggestions) }) { Text(tr("Foreslåede opgaver")) }
            }
        }
    }
}

@Composable
private fun AllGoodCard(modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    HusCard(modifier.fillMaxWidth(), container = c.primaryContainer, accent = c.primary) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Outlined.CheckCircle, c.surface, c.primary, 44.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(tr("Alt er i orden"), style = MaterialTheme.typography.titleMedium, color = c.onPrimaryContainer)
                Text(
                    tr("Intet kræver din opmærksomhed den næste måned."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.onPrimaryContainer,
                )
            }
        }
    }
}

@Composable
private fun AttentionCard(a: Attention, today: LocalDate, nav: Nav, index: Int) {
    val c = MaterialTheme.colorScheme
    val dark = isDarkUi()
    val title: String
    val sub: String
    val pill: String
    val onClick: () -> Unit
    val icon = when (a) {
        is TaskAttention -> Icons.Outlined.Checklist
        is ItemAttention -> Icons.Outlined.Event
    }
    when (a) {
        is TaskAttention -> {
            title = a.task.title
            sub = listOf(tr(a.task.room), Dates.intervalText(a.task.intervalMonths)).filter { it.isNotBlank() }.joinToString(" · ")
            pill = Dates.dueText(a.task.due ?: today, today)
            onClick = { nav.push(Route.TaskEdit(a.task.id)) }
        }
        is ItemAttention -> {
            val exp = a.item.expires ?: today
            title = a.item.title
            sub = "${a.item.type.expiryLabel ?: ""} ${Dates.format(exp)}".trim()
            pill = Dates.expiryText(exp, today)
            onClick = { nav.push(Route.ItemDetail(a.item.id)) }
        }
    }
    val accent = statusAccent(a.days) ?: c.primary
    HusCard(Modifier.fillMaxWidth().appear(index), onClick = onClick, accent = accent) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (dark) {
                IconBadge(icon, c.surfaceContainerHigh, accent, 40.dp)
            } else {
                IconBadge(icon, if (a.days < 0) c.errorContainer else c.surfaceVariant, if (a.days < 0) c.onErrorContainer else c.onSurfaceVariant, 40.dp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (sub.isNotBlank()) {
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(8.dp))
            StatusPill(pill, a.days)
        }
    }
}

// ------------------------------------------------------------------ diagram over kommende frister

/** Antal opgaver og udløb pr. måned de næste 12 måneder (forfaldne tælles med i denne måned). */
private fun dueCounts(data: AppData, today: LocalDate): List<Int> {
    val start = YearMonthKey.from(today)
    val counts = IntArray(12)
    fun add(date: LocalDate?) {
        if (date == null) return
        val months = start.monthsUntil(YearMonthKey.from(date))
        if (months < 12) counts[months.coerceAtLeast(0)]++
    }
    for (t in data.tasks) if (!t.done) add(t.due)
    for (i in data.items) if (i.type.expiryLabel != null) add(i.expires)
    return counts.toList()
}

@Composable
private fun DueChart(counts: List<Int>) {
    val c = MaterialTheme.colorScheme
    val on = LocalAnimations.current
    var go by remember { mutableStateOf(!on) }
    LaunchedEffect(Unit) { go = true }
    val max = (counts.maxOrNull() ?: 1).coerceAtLeast(1)
    val start = remember { YearMonthKey.now() }
    HusCard(Modifier.fillMaxWidth().appear(0), accent = c.tertiary) {
        Column(Modifier.padding(16.dp)) {
            Text(tr("Opgaver og udløb pr. måned"), style = MaterialTheme.typography.titleSmall)
            Row(
                Modifier.fillMaxWidth().height(80.dp).padding(top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                counts.forEachIndexed { i, n ->
                    val target = if (go) (n.toFloat() / max).coerceAtLeast(if (n > 0) 0.14f else 0.04f) else 0.02f
                    val h by animateFloatAsState(
                        targetValue = target,
                        animationSpec = tween(
                            durationMillis = if (on) 650 else 0,
                            delayMillis = if (on) i * 45 else 0,
                            easing = FastOutSlowInEasing,
                        ),
                        label = "bar",
                    )
                    val top = if (i == 0 && n > 0) c.error else c.primary
                    val bottom = if (i == 0 && n > 0) c.tertiary else c.tertiary.copy(alpha = 0.5f)
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight(h.coerceIn(0.02f, 1f))
                            .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp, bottomStart = 1.dp, bottomEnd = 1.dp))
                            .background(
                                if (n > 0) Brush.verticalGradient(listOf(top, bottom))
                                else Brush.verticalGradient(listOf(c.outlineVariant, c.outlineVariant)),
                            ),
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                for (i in counts.indices) {
                    val label = platformMonthName(start.plusMonths(i).month, dk.husmappen.core.T.languageTag(), true)
                    Text(
                        label.uppercase(),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelSmall,
                        color = c.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------------ opret

@Composable
private fun QuickAdd(nav: Nav) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickTile(tr("Dokument"), ItemType.DOKUMENT, Modifier.weight(1f)) { nav.push(Route.ItemEdit(null, ItemType.DOKUMENT)) }
            QuickTile(tr("Udstyr"), ItemType.UDSTYR, Modifier.weight(1f)) { nav.push(Route.ItemEdit(null, ItemType.UDSTYR)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickTile(tr("Faste værdier"), ItemType.VAERDIER, Modifier.weight(1f)) { nav.push(Route.ItemEdit(null, ItemType.VAERDIER)) }
            HusCard(Modifier.weight(1f), onClick = { nav.push(Route.TaskEdit(null)) }, accent = MaterialTheme.colorScheme.error) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    val dark = isDarkUi()
                    val c = MaterialTheme.colorScheme
                    IconBadge(
                        Icons.Outlined.Checklist,
                        if (dark) c.surfaceContainerHigh else c.surfaceVariant,
                        if (dark) c.error else c.onSurfaceVariant,
                        40.dp,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(tr("Opgave"), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

@Composable
private fun QuickTile(label: String, type: ItemType, modifier: Modifier, onClick: () -> Unit) {
    HusCard(modifier, onClick = onClick, accent = typeAccent(type)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            TypeBadge(type, 40.dp)
            Spacer(Modifier.width(10.dp))
            Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
