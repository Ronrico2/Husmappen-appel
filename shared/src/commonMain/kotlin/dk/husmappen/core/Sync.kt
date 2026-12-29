package dk.husmappen.core

/** Hvad en synkronisering ændrede hos den, der fletter. */
data class MergeStats(
    val itemsAdded: Int = 0,
    val itemsUpdated: Int = 0,
    val tasksAdded: Int = 0,
    val tasksUpdated: Int = 0,
    /** Poster og opgaver der var oprettet to steder og nu er lagt sammen til én. */
    val duplicatesMerged: Int = 0,
    /** Poster og opgaver som en sletning hos den anden telefon fjernede her. */
    val removed: Int = 0,
) {
    val total: Int get() = itemsAdded + itemsUpdated + tasksAdded + tasksUpdated + duplicatesMerged + removed

    operator fun plus(o: MergeStats) = MergeStats(
        itemsAdded + o.itemsAdded, itemsUpdated + o.itemsUpdated, tasksAdded + o.tasksAdded,
        tasksUpdated + o.tasksUpdated, duplicatesMerged + o.duplicatesMerged, removed + o.removed,
    )
}

data class MergeResult(val data: AppData, val stats: MergeStats)

/**
 * Fletter to telefoners data uden dubletter.
 *
 * - Samme id er samme post. Den senest ændrede version vinder.
 * - Poster og opgaver med forskellige id men samme indhold (type, titel og rum) regnes for samme post og lægges sammen.
 *   Begge telefoner vælger det mindste id, så de ender med præcis det samme.
 * - Slettede poster følger med som sletningsmærker, så de ikke dukker op igen.
 * - Personlige indstillinger (tema, mail, påmindelser) deles aldrig. Rum lægges sammen.
 */
object Sync {

    const val KEEP_TOMBSTONES_MS: Long = 180L * 24 * 60 * 60 * 1000

    /** Det der sendes til en anden telefon: poster, opgaver, rum, husnavn og sletninger. */
    fun shareable(d: AppData, selection: List<String> = listOf(ALL_HOUSES)): AppData {
        val v = Houses.view(d, selection)
        return AppData(
            settings = Settings(houseName = v.settings.houseName, address = v.settings.address, rooms = v.settings.rooms),
            items = v.items,
            tasks = v.tasks,
            deleted = v.deleted,
            houseId = v.houseId,
            others = v.others,
            houseOrder = v.houseOrder,
        )
    }

    /**
     * Fletter alle huse. Huse med samme id lægges sammen med [merge], huse vi ikke har tilføjes.
     * Det aktive hus og indstillinger for hele appen er uændrede.
     */
    fun mergeAll(local: AppData, remote: AppData, nowMs: Long): MergeResult {
        var houses = Houses.all(local)
        var stats = MergeStats()
        for (r in Houses.all(remote)) {
            val i = houses.indexOfFirst { it.id == r.id }
            if (i >= 0) {
                val l = houses[i]
                val res = merge(Houses.asData(l), Houses.asData(r), nowMs)
                val d = res.data
                houses = houses.toMutableList().also {
                    it[i] = House(l.id, d.settings.houseName, d.settings.address, d.settings.rooms, d.items, d.tasks, d.deleted)
                }
                stats += res.stats
            } else {
                val clean = sanitized(Houses.asData(r))
                houses = houses + House(r.id, r.name, r.address, r.rooms, clean.items, clean.tasks, r.deleted)
                stats += MergeStats(itemsAdded = r.items.size, tasksAdded = r.tasks.size)
            }
        }
        return MergeResult(Houses.compose(local, houses, local.houseId), stats)
    }

    fun normalize(s: String): String = s.trim().lowercase().replace(Regex("\\s+"), " ")

    private fun itemKey(i: Item): String =
        if (i.title.isBlank()) "" else i.type.name + "|" + normalize(i.title) + "|" + normalize(i.room)

    private fun taskKey(t: Task): String =
        if (t.title.isBlank()) "" else normalize(t.title) + "|" + normalize(t.room)

    private fun stamp(i: Item): Long = maxOf(i.updated, i.created)
    private fun stamp(t: Task): Long = maxOf(t.updated, t.created)

    /** Gør filnavne fra en anden telefon sikre, så de aldrig peger uden for bilagsmappen. */
    fun sanitized(d: AppData): AppData = d.copy(
        items = d.items.map { i ->
            i.copy(attachments = i.attachments.map { a ->
                val base = a.file.substringAfterLast('/').substringAfterLast('\\')
                val ok = base.isNotBlank() && base != "." && base != ".."
                a.copy(file = if (ok) base else a.id + ".bin")
            })
        },
    )

    fun merge(local: AppData, remoteRaw: AppData, nowMs: Long): MergeResult {
        val remote = sanitized(remoteRaw)
        // Sletningsmærker: samlet liste, nyeste tidspunkt pr. id.
        val tombs = HashMap<String, Long>()
        for (t in local.deleted + remote.deleted) {
            val old = tombs[t.id]
            if (old == null || t.at > old) tombs[t.id] = t.at
        }

        val items = mergeList(
            local = local.items,
            remote = remote.items,
            tombs = tombs,
            id = { it.id },
            stamp = { stamp(it) },
            key = { itemKey(it) },
            withId = { it, id -> it.copy(id = id) },
            combine = { win, lose, dupe -> if (dupe) combineItems(win, lose) else win },
        )
        val tasks = mergeList(
            local = local.tasks,
            remote = remote.tasks,
            tombs = tombs,
            id = { it.id },
            stamp = { stamp(it) },
            key = { taskKey(it) },
            withId = { it, id -> it.copy(id = id) },
            combine = { win, lose, dupe -> if (dupe) combineTasks(win, lose) else win },
        )

        // Et mærke er overflødigt når posten blev ændret efter sletningen, eller når det er for gammelt.
        val aliveStamp = HashMap<String, Long>()
        items.list.forEach { aliveStamp[it.id] = stamp(it) }
        tasks.list.forEach { aliveStamp[it.id] = stamp(it) }
        val keptTombs = tombs.entries
            .filter { (id, at) -> nowMs - at <= KEEP_TOMBSTONES_MS && (aliveStamp[id]?.let { it <= at } ?: true) }
            .map { Tombstone(it.key, it.value) }
            .sortedBy { it.id }

        val rooms = LinkedHashMap<String, String>()
        for (r in local.settings.rooms + remote.settings.rooms) {
            val k = normalize(r)
            if (k.isNotEmpty() && k !in rooms) rooms[k] = r
        }
        val houseName = local.settings.houseName.ifBlank { remote.settings.houseName }
        val settings = local.settings.copy(houseName = houseName, address = local.settings.address.ifBlank { remote.settings.address }, rooms = rooms.values.toList())

        val stats = MergeStats(
            itemsAdded = items.added,
            itemsUpdated = items.updated,
            tasksAdded = tasks.added,
            tasksUpdated = tasks.updated,
            duplicatesMerged = items.dupes + tasks.dupes,
            removed = items.removed + tasks.removed,
        )
        return MergeResult(AppData(settings, items.list, tasks.list, keptTombs), stats)
    }

    private class ListResult<T>(val list: List<T>, val added: Int, val updated: Int, val dupes: Int, val removed: Int)

    private fun <T> mergeList(
        local: List<T>,
        remote: List<T>,
        tombs: Map<String, Long>,
        id: (T) -> String,
        stamp: (T) -> Long,
        key: (T) -> String,
        withId: (T, String) -> T,
        combine: (win: T, lose: T, dupe: Boolean) -> T,
    ): ListResult<T> {
        val result = LinkedHashMap<String, T>()
        var added = 0
        var updated = 0
        var dupes = 0
        var removed = 0

        fun deleted(x: T): Boolean {
            val at = tombs[id(x)] ?: return false
            return at >= stamp(x)
        }

        for (l in local) {
            if (deleted(l)) removed++ else result[id(l)] = l
        }
        for (r in remote) {
            if (deleted(r)) continue
            val same = result[id(r)]
            if (same != null) {
                if (stamp(r) > stamp(same)) {
                    val merged = combine(r, same, false)
                    if (merged != same) updated++
                    result[id(r)] = merged
                }
                continue
            }
            val k = key(r)
            val twin = if (k.isEmpty()) null else result.values.firstOrNull { key(it) == k && id(it) != id(r) }
            if (twin != null) {
                val rWins = stamp(r) > stamp(twin) || (stamp(r) == stamp(twin) && id(r) < id(twin))
                val win = if (rWins) r else twin
                val lose = if (rWins) twin else r
                val keepId = if (id(r) < id(twin)) id(r) else id(twin)
                val merged = withId(combine(win, lose, true), keepId)
                if (!(keepId == id(twin) && merged == twin)) {
                    result.remove(id(twin))
                    result[keepId] = merged
                    dupes++
                }
            } else {
                result[id(r)] = r
                added++
            }
        }
        return ListResult(result.values.toList(), added, updated, dupes, removed)
    }

    private fun combineItems(win: Item, lose: Item): Item {
        val atts = ArrayList<Attachment>()
        val seen = HashSet<String>()
        for (a in win.attachments + lose.attachments) {
            if (a.id in seen) continue
            // Samme fil under to id (samme navn og type) tæller kun én gang.
            val nameKey = normalize(a.name) + "|" + a.mime
            if (nameKey in seen) continue
            seen.add(a.id)
            seen.add(nameKey)
            atts.add(a)
        }
        val keys = win.values.map { normalize(it.key) }.toHashSet()
        val values = win.values + lose.values.filter { normalize(it.key) !in keys }
        return win.copy(
            notes = win.notes.ifBlank { lose.notes },
            supplier = win.supplier.ifBlank { lose.supplier },
            model = win.model.ifBlank { lose.model },
            purchased = win.purchased ?: lose.purchased,
            expires = win.expires ?: lose.expires,
            values = values,
            attachments = atts,
            created = minOf(win.created.takeIf { it > 0 } ?: Long.MAX_VALUE, lose.created.takeIf { it > 0 } ?: Long.MAX_VALUE)
                .let { if (it == Long.MAX_VALUE) 0L else it },
            updated = maxOf(win.updated, lose.updated),
        )
    }

    private fun combineTasks(win: Task, lose: Task): Task {
        val hist = LinkedHashMap<String, HistoryEntry>()
        for (h in win.history + lose.history) hist.getOrPut(h.date.toString() + "|" + normalize(h.note)) { h }
        return win.copy(
            notes = win.notes.ifBlank { lose.notes },
            due = win.due ?: lose.due,
            history = hist.values.sortedBy { it.date },
            created = minOf(win.created.takeIf { it > 0 } ?: Long.MAX_VALUE, lose.created.takeIf { it > 0 } ?: Long.MAX_VALUE)
                .let { if (it == Long.MAX_VALUE) 0L else it },
            updated = maxOf(win.updated, lose.updated),
        )
    }

    /** Bilag som posterne peger på, men som endnu ikke findes som fil hos denne telefon. */
    fun missingAttachments(data: AppData, hasFile: (Attachment) -> Boolean): List<Attachment> =
        Houses.allItems(data).flatMap { it.attachments }.distinctBy { it.id }.filter { !hasFile(it) }
}
