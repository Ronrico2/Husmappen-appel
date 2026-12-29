@file:OptIn(ExperimentalLayoutApi::class)

package dk.husmappen.ui

import dk.husmappen.core.todayDate
import dk.husmappen.core.tr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dk.husmappen.core.ItemType
import dk.husmappen.core.Logic
import dk.husmappen.data.Store
import kotlinx.datetime.LocalDate

@Composable
fun FolderScreen(store: Store, nav: Nav, pad: PaddingValues) {
    val data = store.data
    val today = todayDate()
    var query by rememberSaveable { mutableStateOf("") }
    var typeName by rememberSaveable { mutableStateOf<String?>(null) }
    val type = typeName?.let { ItemType.fromName(it) }
    val room = nav.folderRoom

    val results = remember(data.items, query, type, room) { Logic.filterItems(data.items, query, type, room) }
    val roomsWithItems = remember(data) { Logic.allRooms(data).filter { r -> data.items.any { it.room == r } } }
    val filtering = query.isNotBlank() || type != null || room != null

    Column(Modifier.fillMaxSize().padding(top = pad.calculateTopPadding())) {
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BigTitle(tr("Mappe"), houseTag(data) + if (data.items.isEmpty()) tr("Dokumenter, udstyr og faste værdier") else tr("{0} poster", data.items.size))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(tr("Søg i alt, fx \"garanti\" eller \"filter\"")) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, contentDescription = tr("Ryd søgning")) }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(50),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
            if (data.items.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = type == null, onClick = { typeName = null }, label = { Text(tr("Alle")) })
                    for (t in ItemType.values()) {
                        FilterChip(
                            selected = type == t,
                            onClick = { typeName = if (type == t) null else t.name },
                            label = { Text(t.plural) },
                        )
                    }
                }
                if (roomsWithItems.size > 1) {
                    RoomChips(roomsWithItems, room, onSelect = { nav.folderRoom = it })
                }
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = pad.calculateBottomPadding() + 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (data.items.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Outlined.Folder,
                        title = tr("Mappen er tom"),
                        text = tr("Gem forsikringer, garantibeviser, manualer og de værdier, du ellers skal lede efter hver gang."),
                    ) {
                        Button(onClick = { nav.push(Route.ItemEdit(null, ItemType.DOKUMENT)) }) { Text(tr("Tilføj det første")) }
                    }
                }
            } else if (results.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Outlined.Search,
                        title = tr("Ingen resultater"),
                        text = if (filtering) tr("Prøv et andet ord eller fjern et filter.") else "",
                    ) {
                        Button(onClick = {
                            query = ""
                            typeName = null
                            nav.folderRoom = null
                        }) { Text(tr("Ryd filtre")) }
                    }
                }
            } else {
                itemsIndexed(results, key = { _, it -> it.id }) { i, item ->
                    ItemRow(item, today, onClick = { nav.push(Route.ItemDetail(item.id)) }, index = i)
                }
            }
        }
    }
}
