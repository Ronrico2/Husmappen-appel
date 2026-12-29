package dk.husmappen.ui

import dk.husmappen.core.tr

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dk.husmappen.core.MergeStats
import dk.husmappen.core.SyncMode
import dk.husmappen.core.SyncReport
import dk.husmappen.data.BtSync
import dk.husmappen.data.NearbyDevice
import dk.husmappen.data.Store
import dk.husmappen.data.SyncOutcome
import java.util.concurrent.CompletableFuture

private sealed interface Phase {
    data object Idle : Phase
    data object Searching : Phase
    data object Listening : Phase
    data class Working(val text: String) : Phase
    data class Finished(val outcome: SyncOutcome) : Phase
}

private class PendingAsk(val peer: String, val mode: SyncMode, val answer: CompletableFuture<Boolean>)

private fun changeText(s: MergeStats, attachments: Int): List<String> {
    val out = ArrayList<String>()
    if (s.itemsAdded > 0) out.add(if (s.itemsAdded == 1) tr("1 ny post") else tr("{0} nye poster", s.itemsAdded))
    if (s.itemsUpdated > 0) out.add(if (s.itemsUpdated == 1) tr("1 post opdateret") else tr("{0} poster opdateret", s.itemsUpdated))
    if (s.tasksAdded > 0) out.add(if (s.tasksAdded == 1) tr("1 ny opgave") else tr("{0} nye opgaver", s.tasksAdded))
    if (s.tasksUpdated > 0) out.add(if (s.tasksUpdated == 1) tr("1 opgave opdateret") else tr("{0} opgaver opdateret", s.tasksUpdated))
    if (s.duplicatesMerged > 0) out.add(if (s.duplicatesMerged == 1) tr("1 dublet slået sammen") else tr("{0} dubletter slået sammen", s.duplicatesMerged))
    if (s.removed > 0) out.add(if (s.removed == 1) tr("1 slettet") else tr("{0} slettet", s.removed))
    if (attachments > 0) out.add(if (attachments == 1) tr("1 bilag modtaget") else tr("{0} bilag modtaget", attachments))
    return out
}

@Composable
fun SyncScreen(store: Store, nav: Nav) {
    val context = LocalContext.current
    val c = MaterialTheme.colorScheme
    val bt = remember { BtSync(context, store) }

    var mode by remember { mutableStateOf(SyncMode.BOTH) }
    var phase by remember { mutableStateOf<Phase>(Phase.Idle) }
    val devices = remember { mutableStateListOf<NearbyDevice>() }
    var search by remember { mutableStateOf<BtSync.Search?>(null) }
    var job by remember { mutableStateOf<BtSync.Job?>(null) }
    var progress by remember { mutableStateOf("") }
    var ask by remember { mutableStateOf<PendingAsk?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var afterPermission by remember { mutableStateOf<(() -> Unit)?>(null) }
    var searchDone by remember { mutableStateOf(false) }

    fun stopAll() {
        search?.stop(); search = null
        job?.cancel(); job = null
    }
    DisposableEffect(Unit) { onDispose { stopAll() } }

    val enableLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (bt.enabled) afterPermission?.invoke() else message = tr("Bluetooth er slået fra.")
        afterPermission = null
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants.values.all { it }) {
            val next = afterPermission
            if (!bt.enabled) enableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            else { afterPermission = null; next?.invoke() }
        } else {
            afterPermission = null
            message = tr("Husmappen skal have lov til at bruge Bluetooth i nærheden for at kunne synkronisere.")
        }
    }
    val discoverableLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }

    fun ensureReady(then: () -> Unit) {
        message = null
        if (!bt.available) { message = tr("Telefonen har ikke Bluetooth."); return }
        afterPermission = then
        if (!BtSync.hasPermissions(context)) {
            permissionLauncher.launch(BtSync.requiredPermissions())
        } else if (!bt.enabled) {
            enableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        } else {
            afterPermission = null
            then()
        }
    }

    fun finish(outcome: SyncOutcome) {
        job = null
        phase = Phase.Finished(outcome)
    }

    fun startSearch() = ensureReady {
        stopAll()
        devices.clear()
        searchDone = false
        phase = Phase.Searching
        search = bt.startSearch(
            onFound = { d ->
                val i = devices.indexOfFirst { it.address == d.address }
                if (i >= 0) devices[i] = d else devices.add(d)
            },
            onFinished = { searchDone = true },
        )
        if (search == null) {
            phase = Phase.Idle
            message = tr("Kunne ikke søge efter telefoner. Tjek at Bluetooth er slået til.")
        }
    }

    fun connectTo(d: NearbyDevice) {
        search?.stop(); search = null
        progress = tr("Forbinder …")
        phase = Phase.Working(progress)
        job = bt.connect(d.address, mode, onProgress = { progress = it }, onResult = { finish(it) })
    }

    fun startListening() = ensureReady {
        stopAll()
        phase = Phase.Listening
        progress = tr("Venter på en anden telefon …")
        discoverableLauncher.launch(
            Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120),
        )
        job = bt.listen(
            onProgress = { progress = it },
            askUser = { peer, m ->
                val future = CompletableFuture<Boolean>()
                ask = PendingAsk(peer, m, future)
                try { future.get() } catch (e: Exception) { false }
            },
            onResult = { finish(it) },
        )
    }

    OverlayPage(
        title = tr("Synkroniser telefoner"),
        onBack = {
            stopAll()
            nav.pop()
        },
    ) {
        Text(
            tr("Hold to telefoner ved siden af hinanden, og sørg for at Husmappen er åben på begge. Data sendes direkte mellem telefonerne via Bluetooth. Intet går via internettet."),
            style = MaterialTheme.typography.bodyMedium,
            color = c.onSurfaceVariant,
        )

        val p = phase
        when (p) {
            is Phase.Finished -> ResultView(p.outcome, onAgain = { phase = Phase.Idle })
            is Phase.Working -> {
                HusCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                        Spacer(Modifier.width(14.dp))
                        Text(progress, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                OutlinedButton(onClick = { stopAll(); phase = Phase.Idle }) { Text(tr("Afbryd")) }
            }
            is Phase.Listening -> {
                HusCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(progress, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                tr("Tryk «Find telefon» på den anden telefon, og vælg denne."),
                                style = MaterialTheme.typography.bodySmall,
                                color = c.onSurfaceVariant,
                            )
                        }
                    }
                }
                OutlinedButton(onClick = { stopAll(); phase = Phase.Idle }) { Text(tr("Stop")) }
            }
            else -> {
                val houseCount = dk.husmappen.core.Houses.all(store.data).size
                val nothingPicked = houseCount > 1 && dk.husmappen.core.Houses.pick(store.data, store.data.settings.syncHouses).isEmpty()
                if (houseCount > 1) {
                    SectionLabel(tr("Hvilke huse deler du"))
                    HousePicker(store, store.data.settings.syncHouses) { sel -> store.updateSettings { it.copy(syncHouses = sel) } }
                    Text(
                        tr("Den anden telefon får de huse du vælger her. Huse du ikke har, men den anden telefon deler, bliver lagt til hos dig."),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                    )
                }
                SectionLabel(tr("Hvad skal ske"))
                HusCard(Modifier.fillMaxWidth()) {
                    SyncMode.values().forEach { m ->
                        Row(
                            Modifier.fillMaxWidth().clickable { mode = m }.padding(horizontal = 12.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = mode == m, onClick = { mode = m })
                            Text(m.label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                Text(
                    tr("Valget gælder, når du er den der finder den anden telefon. Opgaver og poster der er ens, bliver kun til én. Indstillinger som tema og mail deles ikke."),
                    style = MaterialTheme.typography.bodySmall,
                    color = c.onSurfaceVariant,
                )

                SectionLabel(tr("Find en telefon"))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(enabled = !nothingPicked, onClick = { startSearch() }) { Text(if (p is Phase.Searching) tr("Søg igen") else tr("Find telefon")) }
                    OutlinedButton(enabled = !nothingPicked, onClick = { startListening() }) { Text(tr("Vent på synkronisering")) }
                }

                if (p is Phase.Searching) {
                    HusCard(Modifier.fillMaxWidth()) {
                        if (devices.isEmpty()) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (!searchDone) {
                                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(12.dp))
                                }
                                Text(
                                    if (searchDone) tr("Ingen telefoner fundet. Tryk «Vent på synkronisering» på den anden telefon, og søg igen.") else tr("Søger …"),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        } else {
                            val sorted = devices.sortedWith(compareByDescending<NearbyDevice> { it.isPhone }.thenBy { it.name.lowercase() })
                            sorted.forEachIndexed { i, d ->
                                if (i > 0) HorizontalDivider(color = c.outlineVariant)
                                Row(
                                    Modifier.fillMaxWidth().clickable { connectTo(d) }.padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(d.name, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            if (d.paired) tr("Parret tidligere") else tr("Fundet i nærheden"),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = c.onSurfaceVariant,
                                        )
                                    }
                                    Text(tr("Vælg"), color = c.primary, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                    Text(
                        tr("Telefonen på den anden side skal have «Vent på synkronisering» åben. Andre Bluetooth-enheder står også på listen."),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                    )
                }
            }
        }

        message?.let { Text(it, color = c.error, style = MaterialTheme.typography.bodyMedium) }
    }

    ask?.let { a ->
        val text = when (a.mode) {
            SyncMode.PUSH -> tr("{0} sender sine poster og opgaver til dig, og de lægges sammen med dine. Er det din egen telefon?", a.peer)
            SyncMode.PULL -> tr("{0} vil hente dine poster og opgaver. Dine egne ændres ikke. Er det din egen telefon?", a.peer)
            SyncMode.BOTH -> tr("{0} udveksler poster og opgaver med dig begge veje. Er det din egen telefon?", a.peer)
        }
        ConfirmDialog(
            title = tr("Synkronisere med {0}?", a.peer),
            text = text,
            confirmText = tr("Ja, synkronisér"),
            onConfirm = { ask = null; a.answer.complete(true) },
            onDismiss = { ask = null; a.answer.complete(false) },
        )
    }
}

@Composable
private fun ResultView(outcome: SyncOutcome, onAgain: () -> Unit) {
    val c = MaterialTheme.colorScheme
    when (outcome) {
        is SyncOutcome.Done -> {
            val r: SyncReport = outcome.report
            val mine = changeText(r.stats, r.attachmentsReceived)
            val theirs = changeText(r.peerStats, 0)
            HusCard(Modifier.fillMaxWidth(), accent = c.primary) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("Synkroniseret med {0}", r.peerName), style = MaterialTheme.typography.titleMedium)
                    Text(
                        tr("På denne telefon: {0}", if (mine.isEmpty()) tr("ingen ændringer") else mine.joinToString(", ")),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        tr("På {0}: {1}", r.peerName, if (theirs.isEmpty()) tr("ingen ændringer") else theirs.joinToString(", ")),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (r.attachmentsSent > 0) {
                        Text(
                            if (r.attachmentsSent == 1) tr("1 bilag sendt") else tr("{0} bilag sendt", r.attachmentsSent),
                            style = MaterialTheme.typography.bodySmall,
                            color = c.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        is SyncOutcome.Rejected -> HusCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(tr("Afvist"), style = MaterialTheme.typography.titleMedium)
                Text(outcome.message, style = MaterialTheme.typography.bodyMedium)
            }
        }
        is SyncOutcome.Failed -> HusCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(tr("Det lykkedes ikke"), style = MaterialTheme.typography.titleMedium, color = c.error)
                Text(outcome.message, style = MaterialTheme.typography.bodyMedium)
                Text(
                    tr("Data blev ikke ødelagt. Ændringer der nåede frem, er med, og næste synkronisering tager resten."),
                    style = MaterialTheme.typography.bodySmall,
                    color = c.onSurfaceVariant,
                )
            }
        }
    }
    OutlinedButton(onClick = onAgain) { Text(tr("Tilbage")) }
}
