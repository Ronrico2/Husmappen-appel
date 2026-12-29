package dk.husmappen.ui

import dk.husmappen.core.todayDate
import dk.husmappen.core.tr

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dk.husmappen.core.Dates
import dk.husmappen.core.Logic
import dk.husmappen.core.Task
import dk.husmappen.data.Store
import kotlinx.datetime.LocalDate

@Composable
fun TasksScreen(store: Store, nav: Nav, pad: PaddingValues) {
    val data = store.data
    val today = todayDate()
    val groups = remember(data.tasks, today) { Logic.groupTasks(data.tasks, today) }
    var showDone by rememberSaveable { mutableStateOf(false) }

    fun toggle(task: Task) {
        if (task.done) {
            store.saveTask(task.copy(done = false))
            return
        }
        val updated = Logic.completeTask(task, today)
        store.saveTask(updated)
        val message = if (updated.done) tr("Udført") else tr("Udført. Næste gang {0}", Dates.format(updated.due ?: today))
        nav.say(message, tr("Fortryd")) { store.saveTask(task) }
    }

    val active = groups.overdue.size + groups.soon.size + groups.later.size + groups.undated.size

    LazyColumn(
        contentPadding = PaddingValues(
            top = pad.calculateTopPadding() + 4.dp,
            bottom = pad.calculateBottomPadding() + 96.dp,
            start = 20.dp,
            end = 20.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            BigTitle(
                tr("Opgaver"),
                houseTag(data) + when {
                    data.tasks.isEmpty() -> tr("Vedligeholdelse der skal huskes")
                    active == 0 -> tr("Alt er udført")
                    active == 1 -> tr("1 aktiv opgave")
                    else -> tr("{0} aktive opgaver", active)
                },
            )
        }

        if (data.tasks.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Outlined.Checklist,
                    title = tr("Ingen opgaver endnu"),
                    text = tr("Tilføj tilbagevendende opgaver som rens af tagrender og test af røgalarmer, så får du en påmindelse, når de forfalder."),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Button(onClick = { nav.push(Route.Suggestions) }) { Text(tr("Se forslag")) }
                        OutlinedButton(onClick = { nav.push(Route.TaskEdit(null)) }) { Text(tr("Opret selv")) }
                    }
                }
            }
        }

        taskSection(tr("Over tid"), groups.overdue, today, ::toggle, nav)
        taskSection(tr("Næste 30 dage"), groups.soon, today, ::toggle, nav)
        taskSection(tr("Senere"), groups.later, today, ::toggle, nav)
        taskSection(tr("Uden dato"), groups.undated, today, ::toggle, nav)

        if (groups.done.isNotEmpty()) {
            item(key = "done-header") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { showDone = !showDone }
                        .padding(vertical = 10.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        tr("Udførte ({0})", groups.done.size),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        if (showDone) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (showDone) {
                items(groups.done, key = { "done-" + it.id }) { t ->
                    TaskRow(t, today, onToggle = { toggle(t) }, onClick = { nav.push(Route.TaskEdit(t.id)) })
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.taskSection(
    title: String,
    tasks: List<Task>,
    today: LocalDate,
    onToggle: (Task) -> Unit,
    nav: Nav,
) {
    if (tasks.isEmpty()) return
    item(key = "header-$title") { SectionLabel(title) }
    itemsIndexed(tasks, key = { _, t -> t.id }) { i, t ->
        TaskRow(t, today, onToggle = { onToggle(t) }, onClick = { nav.push(Route.TaskEdit(t.id)) }, index = i)
    }
}
