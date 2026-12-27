package dk.husmappen.ui

import dk.husmappen.core.tr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dk.husmappen.core.Dates
import dk.husmappen.core.SuggestedTask
import dk.husmappen.core.Suggestions
import dk.husmappen.data.Store

private fun norm(s: String) = s.trim().lowercase()

/** Valgt-tilstand for listen med foreslåede opgaver. */
class SuggestionSelection(existingTitles: Set<String>) {
    val existing: Set<String> = existingTitles
    var selected by mutableStateOf(
        Suggestions.tasks.filter { it.preselected && norm(it.title) !in existingTitles && norm(tr(it.title)) !in existingTitles }.map { it.key }.toSet(),
    )

    fun isTaken(s: SuggestedTask) = norm(s.title) in existing || norm(tr(s.title)) in existing

    fun toggle(s: SuggestedTask) {
        if (isTaken(s)) return
        selected = if (s.key in selected) selected - s.key else selected + s.key
    }

    fun chosen(): List<SuggestedTask> = Suggestions.tasks.filter { it.key in selected && !isTaken(it) }
}

@Composable
fun rememberSelection(store: Store): SuggestionSelection =
    remember { SuggestionSelection(store.data.tasks.map { norm(it.title) }.toSet()) }

@Composable
fun SuggestionPicker(selection: SuggestionSelection) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (s in Suggestions.tasks) {
            val taken = selection.isTaken(s)
            HusCard(Modifier.fillMaxWidth(), onClick = { selection.toggle(s) }) {
                Row(Modifier.padding(start = 8.dp, end = 16.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = taken || s.key in selection.selected, onCheckedChange = { selection.toggle(s) }, enabled = !taken)
                    Column(Modifier.weight(1f)) {
                        Text(tr(s.title), style = MaterialTheme.typography.titleSmall)
                        val sub = buildList {
                            add(Dates.intervalText(s.intervalMonths))
                            if (s.room.isNotBlank()) add(tr(s.room))
                            if (taken) add(tr("allerede tilføjet"))
                        }
                        Text(sub.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun SuggestionsScreen(store: Store, nav: Nav) {
    val selection = rememberSelection(store)
    val count = selection.chosen().size
    OverlayPage(title = tr("Foreslåede opgaver"), onBack = { nav.pop() }) {
        Text(
            tr("Almindelig vedligeholdelse af et hus. Vælg dem du vil have med. Fristerne kan du rette bagefter."),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SuggestionPicker(selection)
        Button(
            onClick = {
                val added = store.addSuggested(selection.chosen())
                nav.pop()
                nav.say(if (added == 1) tr("1 opgave tilføjet") else tr("{0} opgaver tilføjet", added))
            },
            enabled = count > 0,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (count == 1) tr("Tilføj 1 opgave") else tr("Tilføj {0} opgaver", count))
        }
    }
}
