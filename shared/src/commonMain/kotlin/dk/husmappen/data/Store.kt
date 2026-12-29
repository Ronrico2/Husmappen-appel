package dk.husmappen.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dk.husmappen.core.AppData
import dk.husmappen.core.Attachment
import dk.husmappen.core.Houses
import dk.husmappen.core.Item
import dk.husmappen.core.MergeStats
import dk.husmappen.core.Serialization
import dk.husmappen.core.Settings
import dk.husmappen.core.SuggestedTask
import dk.husmappen.core.Suggestions
import dk.husmappen.core.Sync
import dk.husmappen.core.Task
import dk.husmappen.core.Tombstone
import dk.husmappen.core.newId
import dk.husmappen.core.nowMillis
import dk.husmappen.core.todayDate
import dk.husmappen.core.tr
import dk.husmappen.platform.PlatformUri
import dk.husmappen.platform.cancelReminders
import dk.husmappen.platform.cacheDirPath
import dk.husmappen.platform.filesDirPath
import dk.husmappen.platform.importPicked
import dk.husmappen.platform.onDataPersisted
import dk.husmappen.platform.runOnMainBlocking
import dk.husmappen.platform.scheduleReminders
import dk.husmappen.platform.SystemFileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.Source
import okio.buffer

/**
 * Appens eneste datakilde. Alt ligger lokalt på telefonen:
 * data.json (poster, opgaver, indstillinger) og mappen attachments (bilag).
 */
class Store {

    private val fs = SystemFileSystem
    private val filesDir: Path = filesDirPath().toPath()
    private val dataFile: Path = filesDir / "data.json"
    val attachDir: Path = (filesDir / "attachments").also { fs.createDirectories(it) }

    var data by mutableStateOf(AppData())
        private set

    /** Bilag der er delt ind i appen udefra og venter på at blive gemt som en post. */
    var incoming by mutableStateOf<List<Attachment>>(emptyList())

    /** Sættes hvis datafilen var ødelagt ved start. */
    var loadProblem by mutableStateOf<String?>(null)

    // ---------------------------------------------------------------- læsning og skrivning

    fun load() {
        if (fs.exists(dataFile)) {
            try {
                data = Serialization.fromJson(fs.read(dataFile) { readUtf8() })
            } catch (e: Exception) {
                val bad = filesDir / "data-ødelagt-${nowMillis()}.json"
                try {
                    fs.atomicMove(dataFile, bad)
                } catch (e2: Exception) {
                    // Filen bliver bare liggende.
                }
                loadProblem = tr("Datafilen kunne ikke læses. Den er gemt som {0} og appen starter forfra.", bad.name)
            }
        }
        cleanOrphans()
    }

    private fun persist() {
        atomicWrite(Serialization.toJson(data))
        onDataPersisted(data)
    }

    /** Skriver først en midlertidig fil og omdøber den bagefter, så en afbrudt skrivning aldrig ødelægger data. */
    private fun atomicWrite(json: String) {
        try {
            val tmp = filesDir / "data.json.tmp"
            fs.write(tmp) { writeUtf8(json) }
            fs.atomicMove(tmp, dataFile)
        } catch (e: Exception) {
            // Næste ændring prøver igen. Data ligger stadig i hukommelsen.
        }
    }

    /** Skrivninger sker straks, så der er intet at vente på. Beholdt så kaldere ikke behøver ændres. */
    fun flush() {
    }

    private fun update(block: (AppData) -> AppData) {
        data = stampChanges(data, block(data))
        persist()
    }

    /**
     * Sætter ændringstidspunkt på det der er ændret, og lægger et sletningsmærke for det der er væk.
     * Det er det, der gør at to telefoner kan blive enige om hvad der er nyest, og hvad der er slettet.
     */
    private fun stampChanges(old: AppData, new: AppData): AppData {
        val now = nowMillis()
        val oldItems = old.items.associateBy { it.id }
        val oldTasks = old.tasks.associateBy { it.id }
        val items = new.items.map { n ->
            val o = oldItems[n.id]
            if (o == null) { if (n.updated == 0L) n.copy(updated = now) else n }
            else if (o != n && n.updated == o.updated) n.copy(updated = now) else n
        }
        val tasks = new.tasks.map { n ->
            val o = oldTasks[n.id]
            if (o == null) { if (n.updated == 0L) n.copy(updated = now) else n }
            else if (o != n && n.updated == o.updated) n.copy(updated = now) else n
        }
        val gone = (oldItems.keys - items.map { it.id }.toSet()) + (oldTasks.keys - tasks.map { it.id }.toSet())
        var deleted = new.deleted
        if (gone.isNotEmpty()) {
            deleted = deleted.filter { it.id !in gone } + gone.map { Tombstone(it, now) }
        }
        return new.copy(items = items, tasks = tasks, deleted = deleted)
    }

    /** Fjerner bilagsfiler som ingen post peger på (efter slettede poster eller afbrudte redigeringer). */
    private fun cleanOrphans() {
        val used = Houses.allItems(data).flatMap { it.attachments }.map { it.file }.toSet()
        try {
            for (f in fs.list(attachDir)) if (f.name !in used) fs.delete(f)
        } catch (e: Exception) {
            // Mappen kan mangle. Så er der intet at rydde.
        }
    }

    // ---------------------------------------------------------------- poster

    fun item(id: String): Item? = data.items.firstOrNull { it.id == id }

    fun saveItem(item: Item) {
        val now = nowMillis()
        val exists = data.items.any { it.id == item.id }
        val stamped = item.copy(created = if (item.created == 0L) now else item.created, updated = now)
        update { d ->
            d.copy(items = if (exists) d.items.map { old -> if (old.id == stamped.id) stamped else old } else d.items + stamped)
        }
    }

    fun deleteItem(id: String) {
        update { d -> d.copy(items = d.items.filter { it.id != id }) }
    }

    // ---------------------------------------------------------------- opgaver

    fun task(id: String): Task? = data.tasks.firstOrNull { it.id == id }

    fun saveTask(task: Task) {
        val now = nowMillis()
        val exists = data.tasks.any { it.id == task.id }
        val stamped = task.copy(created = if (task.created == 0L) now else task.created)
        update { d ->
            d.copy(tasks = if (exists) d.tasks.map { old -> if (old.id == stamped.id) stamped else old } else d.tasks + stamped)
        }
    }

    fun deleteTask(id: String) {
        update { d -> d.copy(tasks = d.tasks.filter { it.id != id }) }
    }

    /** Tilføjer foreslåede opgaver. Opgaver med samme titel som en eksisterende springes over. */
    fun addSuggested(selected: List<SuggestedTask>): Int {
        val today = todayDate()
        val now = nowMillis()
        val existing = data.tasks.map { it.title.trim().lowercase() }.toSet()
        val fresh = selected
            .filter { it.title.trim().lowercase() !in existing && tr(it.title).trim().lowercase() !in existing }
            .map { s -> Suggestions.toTask(s, today, Suggestions.tasks.indexOf(s).coerceAtLeast(0), now) }
        if (fresh.isNotEmpty()) update { d -> d.copy(tasks = d.tasks + fresh) }
        return fresh.size
    }

    // ---------------------------------------------------------------- huse

    /** Skifter hus. Ændrer ikke på poster, så det må ikke gå gennem update(), der ville tro at posterne var slettet. */
    private fun setHouses(next: AppData) {
        data = next
        persist()
    }

    fun switchHouse(id: String) = setHouses(Houses.switchTo(data, id))

    /** Opretter et nyt hus og skifter til det. */
    fun addHouse(name: String, address: String) = setHouses(Houses.add(data, name, address))

    fun editHouse(id: String, name: String, address: String) = setHouses(Houses.edit(data, id, name, address))

    fun removeHouse(id: String) {
        setHouses(Houses.remove(data, id))
        cleanOrphans()
    }

    // ---------------------------------------------------------------- indstillinger og rum

    fun updateSettings(block: (Settings) -> Settings) {
        val before = data.settings
        val after = block(before)
        update { d -> d.copy(settings = after) }
        if (after.reminders != before.reminders) {
            if (after.reminders) scheduleReminders() else cancelReminders()
        }
    }

    fun transform(block: (AppData) -> AppData) = update(block)

    // ---------------------------------------------------------------- bilag

    fun fileFor(att: Attachment): Path = attachDir / att.file

    /** Kopierer en fil ind i appens egen mappe. Skal kaldes fra en baggrundstråd. */
    fun importAttachment(uri: PlatformUri, fallbackMime: String? = null): Attachment? {
        return try {
            val id = newId()
            val done = importPicked(uri, attachDir.toString(), id, fallbackMime) ?: return null
            Attachment(id, done.displayName, done.storedName, done.mime)
        } catch (e: Exception) {
            null
        }
    }

    /** Tager imod et foto fra kameraet (en JPEG-fil et andet sted) og lægger det i appens mappe. */
    fun adoptCameraFile(path: String): Attachment? {
        val file = path.toPath()
        if (!fs.exists(file) || (fs.metadataOrNull(file)?.size ?: 0L) == 0L) return null
        val id = newId()
        val dest = attachDir / "$id.jpg"
        fs.copy(file, dest)
        try { fs.delete(file) } catch (e: Exception) { }
        return Attachment(id, tr("Foto {0}.jpg", dk.husmappen.core.Dates.format(todayDate())), dest.name, "image/jpeg")
    }

    /** Opretter stien til et nyt kamerabillede i den midlertidige mappe. */
    fun newCameraPath(): String {
        val dir = cacheDirPath().toPath() / "camera"
        fs.createDirectories(dir)
        return (dir / "foto-${nowMillis()}.jpg").toString()
    }

    // ---------------------------------------------------------------- gendannelse

    /** Erstatter alle data og bilag med indholdet fra en sikkerhedskopi. */
    fun replaceAll(newData: AppData, attachmentsSource: Path?) {
        flush()
        for (f in fs.list(attachDir)) fs.delete(f)
        if (attachmentsSource != null && fs.exists(attachmentsSource)) {
            for (f in fs.list(attachmentsSource)) fs.copy(f, attachDir / f.name)
        }
        val wasReminders = data.settings.reminders
        data = newData.copy(settings = newData.settings.copy(onboarded = true))
        persist()
        flush()
        if (data.settings.reminders != wasReminders) {
            if (data.settings.reminders) scheduleReminders() else cancelReminders()
        }
    }

    // ---------------------------------------------------------------- synkronisering

    /** Kører noget på hovedtråden og venter på resultatet. Bruges af Bluetooth-tråden. */
    fun <T> onMain(block: () -> T): T = runOnMainBlocking(block)

    /** Det der må deles med en anden telefon. */
    fun syncSnapshot(): AppData = onMain { Sync.shareable(data, data.settings.syncHouses) }

    /** Fletter en anden telefons data ind. Må kaldes fra enhver tråd. */
    fun mergeRemote(remote: AppData): MergeStats = onMain {
        val now = nowMillis()
        val result = Sync.mergeAll(data, remote, now)
        data = result.data.copy(settings = result.data.settings.copy(lastSync = now))
        persist()
        result.stats
    }

    /** Bilag som posterne peger på, men som ikke findes som fil her. */
    fun missingAttachments(): List<Attachment> = onMain {
        Sync.missingAttachments(data) { att -> fs.exists(attachDir / att.file) }
    }

    fun attachmentFile(id: String): Path? = onMain {
        Houses.allItems(data).asSequence().flatMap { it.attachments.asSequence() }.firstOrNull { it.id == id }
            ?.let { attachDir / it.file }?.takeIf { fs.exists(it) }
    }

    /** Gemmer et bilag modtaget fra en anden telefon. Filnavnet kommer fra vores egen, rensede post. */
    fun saveReceivedAttachment(id: String, input: Source) {
        val att = onMain { Houses.allItems(data).asSequence().flatMap { it.attachments.asSequence() }.firstOrNull { it.id == id } }
            ?: throw Exception(tr("Ukendt bilag"))
        val name = att.file
        if (name.contains('/') || name.contains('\\') || name == ".." || name == ".") throw Exception(tr("Ugyldigt filnavn"))
        val tmp = attachDir / "$id.part"
        fs.write(tmp) { writeAll(input) }
        fs.atomicMove(tmp, attachDir / name)
    }
}
