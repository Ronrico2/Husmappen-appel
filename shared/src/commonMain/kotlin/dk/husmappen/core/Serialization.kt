package dk.husmappen.core

import kotlinx.datetime.LocalDate

/** Omsætter appens data til og fra JSON. Tolerant over for manglende felter, så gamle filer kan læses. */
object Serialization {

    const val VERSION = 1

    fun toJson(data: AppData, pretty: Boolean = false): String = Json.stringify(toMap(data), pretty)

    fun fromJson(text: String): AppData {
        val root = Json.parse(text)
        require(root is Map<*, *>) { "Filen er ikke en gyldig Husmappen-fil" }
        return fromMap(root.asObj())
    }

    fun toMap(d: AppData): Map<String, Any?> = linkedMapOf(
        "v" to VERSION,
        "settings" to settingsMap(d.settings),
        "items" to d.items.map { itemMap(it) },
        "tasks" to d.tasks.map { taskMap(it) },
        "deleted" to d.deleted.map { linkedMapOf("id" to it.id, "at" to it.at) },
        "houseId" to d.houseId,
        "order" to d.houseOrder,
        "others" to d.others.map { houseMap(it) },
    )

    private fun tombMap(t: Tombstone) = linkedMapOf<String, Any?>("id" to t.id, "at" to t.at)

    private fun houseMap(h: House) = linkedMapOf<String, Any?>(
        "id" to h.id,
        "name" to h.name,
        "address" to h.address,
        "rooms" to h.rooms,
        "items" to h.items.map { itemMap(it) },
        "tasks" to h.tasks.map { taskMap(it) },
        "deleted" to h.deleted.map { tombMap(it) },
    )

    private fun tombsFrom(v: Any?): List<Tombstone> = v.asList().mapNotNull {
        val t = it.asObj()
        val id = t.str("id")
        if (id.isBlank()) null else Tombstone(id, t.long("at"))
    }

    private fun houseFrom(m: Map<String, Any?>): House? {
        val id = m.str("id")
        if (id.isBlank()) return null
        return House(
            id = id,
            name = m.str("name"),
            address = m.str("address"),
            rooms = if (m.containsKey("rooms")) m["rooms"].asList().mapNotNull { it as? String } else DefaultRooms,
            items = m["items"].asList().map { itemFrom(it.asObj()) },
            tasks = m["tasks"].asList().map { taskFrom(it.asObj()) },
            deleted = tombsFrom(m["deleted"]),
        )
    }

    fun fromMap(m: Map<String, Any?>): AppData {
        val settings = if (m.containsKey("settings")) settingsFrom(m["settings"].asObj()) else Settings()
        return AppData(
            settings = settings,
            items = m["items"].asList().map { itemFrom(it.asObj()) },
            tasks = m["tasks"].asList().map { taskFrom(it.asObj()) },
            deleted = tombsFrom(m["deleted"]),
            houseId = m.str("houseId").ifBlank { FIRST_HOUSE_ID },
            others = m["others"].asList().mapNotNull { houseFrom(it.asObj()) },
            houseOrder = m["order"].asList().mapNotNull { it as? String },
        )
    }

    private fun date(s: String): LocalDate? = if (s.isBlank()) null else try {
        LocalDate.parse(s)
    } catch (e: Exception) {
        null
    }

    private fun settingsMap(s: Settings) = linkedMapOf<String, Any?>(
        "houseName" to s.houseName,
        "address" to s.address,
        "rooms" to s.rooms,
        "reminders" to s.reminders,
        "onboarded" to s.onboarded,
        "theme" to s.theme,
        "dynamicColor" to s.dynamicColor,
        "animations" to s.animations,
        "lastBackup" to s.lastBackup,
        "autoBackup" to s.autoBackup,
        "mailTo" to s.mailTo,
        "smtpHost" to s.smtpHost,
        "smtpPort" to s.smtpPort,
        "smtpSecurity" to s.smtpSecurity,
        "smtpUser" to s.smtpUser,
        "lastAutoBackup" to s.lastAutoBackup,
        "autoBackupError" to s.autoBackupError,
        "autoBackupErrorAt" to s.autoBackupErrorAt,
        "lastSync" to s.lastSync,
        "language" to s.language,
        "notifyOtherHouses" to s.notifyOtherHouses,
        "mailHouses" to s.mailHouses,
        "syncHouses" to s.syncHouses,
    )

    private fun settingsFrom(m: Map<String, Any?>): Settings {
        val rooms = if (m.containsKey("rooms")) m["rooms"].asList().mapNotNull { it as? String } else DefaultRooms
        return Settings(
            houseName = m.str("houseName"),
            address = m.str("address"),
            rooms = rooms,
            reminders = m.bool("reminders"),
            onboarded = m.bool("onboarded"),
            theme = m.int("theme"),
            dynamicColor = m.bool("dynamicColor"),
            animations = if (m.containsKey("animations")) m.bool("animations") else true,
            lastBackup = m.long("lastBackup"),
            autoBackup = m.int("autoBackup"),
            mailTo = m.str("mailTo"),
            smtpHost = m.str("smtpHost"),
            smtpPort = m.int("smtpPort", 465),
            smtpSecurity = m.int("smtpSecurity"),
            smtpUser = m.str("smtpUser"),
            lastAutoBackup = m.long("lastAutoBackup"),
            autoBackupError = m.str("autoBackupError"),
            autoBackupErrorAt = m.long("autoBackupErrorAt"),
            lastSync = m.long("lastSync"),
            language = m.str("language"),
            notifyOtherHouses = m.bool("notifyOtherHouses"),
            mailHouses = if (m.containsKey("mailHouses")) m["mailHouses"].asList().mapNotNull { it as? String } else listOf(ALL_HOUSES),
            syncHouses = if (m.containsKey("syncHouses")) m["syncHouses"].asList().mapNotNull { it as? String } else listOf(ALL_HOUSES),
        )
    }

    private fun itemMap(i: Item) = linkedMapOf<String, Any?>(
        "id" to i.id,
        "type" to i.type.name,
        "title" to i.title,
        "room" to i.room,
        "notes" to i.notes,
        "supplier" to i.supplier,
        "model" to i.model,
        "purchased" to (i.purchased?.toString() ?: ""),
        "expires" to (i.expires?.toString() ?: ""),
        "values" to i.values.map { linkedMapOf("k" to it.key, "v" to it.value) },
        "attachments" to i.attachments.map {
            linkedMapOf("id" to it.id, "name" to it.name, "file" to it.file, "mime" to it.mime)
        },
        "created" to i.created,
        "updated" to i.updated,
    )

    private fun itemFrom(m: Map<String, Any?>) = Item(
        id = m.str("id").ifBlank { newId() },
        type = ItemType.fromName(m.str("type")),
        title = m.str("title"),
        room = m.str("room"),
        notes = m.str("notes"),
        supplier = m.str("supplier"),
        model = m.str("model"),
        purchased = date(m.str("purchased")),
        expires = date(m.str("expires")),
        values = m["values"].asList().map { KeyValue(it.asObj().str("k"), it.asObj().str("v")) },
        attachments = m["attachments"].asList().map {
            val a = it.asObj()
            Attachment(a.str("id").ifBlank { newId() }, a.str("name"), a.str("file"), a.str("mime", "application/octet-stream"))
        },
        created = m.long("created"),
        updated = m.long("updated"),
    )

    private fun taskMap(t: Task) = linkedMapOf<String, Any?>(
        "id" to t.id,
        "title" to t.title,
        "room" to t.room,
        "interval" to t.intervalMonths,
        "due" to (t.due?.toString() ?: ""),
        "notes" to t.notes,
        "done" to t.done,
        "history" to t.history.map { linkedMapOf("d" to it.date.toString(), "n" to it.note) },
        "created" to t.created,
        "updated" to t.updated,
    )

    private fun taskFrom(m: Map<String, Any?>) = Task(
        id = m.str("id").ifBlank { newId() },
        title = m.str("title"),
        room = m.str("room"),
        intervalMonths = m.int("interval"),
        due = date(m.str("due")),
        notes = m.str("notes"),
        done = m.bool("done"),
        history = m["history"].asList().mapNotNull {
            val h = it.asObj()
            val d = date(h.str("d"))
            if (d == null) null else HistoryEntry(d, h.str("n"))
        },
        created = m.long("created"),
        updated = m.long("updated"),
    )
}
