package dk.husmappen.core

import kotlinx.datetime.LocalDate
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Datoer og danske tekster. Alt tager 'today' som parameter, så det kan testes. */
object Dates {
    private val MONTHS = arrayOf("jan.", "feb.", "mar.", "apr.", "maj", "jun.", "jul.", "aug.", "sep.", "okt.", "nov.", "dec.")
    private val MONTHS_LONG = arrayOf(
        "januar", "februar", "marts", "april", "maj", "juni", "juli", "august", "september", "oktober", "november", "december",
    )

    fun format(d: LocalDate): String =
        if (T.code == T.BASE) "${d.dayOfMonth}. ${MONTHS[d.monthNumber - 1]} ${d.year}"
        else platformFormatDate(d, T.languageTag())

    fun monthName(month: Int): String =
        if (T.code == T.BASE) MONTHS_LONG[month - 1]
        else platformMonthName(month, T.languageTag(), false)

    fun daysBetween(from: LocalDate, to: LocalDate): Int = daysBetweenDates(from, to)

    /** Material-datovælgeren regner i millisekunder fra UTC-midnat. */
    fun toPickerMillis(d: LocalDate): Long = d.toUtcMidnightMillis()

    fun fromPickerMillis(ms: Long): LocalDate = Instant.fromEpochMilliseconds(ms).toLocalDateTime(TimeZone.UTC).date

    /** "3 dage over tid", "I dag", "Om 12 dage" … til opgaver. */
    fun dueText(date: LocalDate, today: LocalDate): String {
        val d = daysBetween(today, date)
        return when {
            d == -1 -> tr("1 dag over tid")
            d < 0 -> tr("{0} dage over tid", -d)
            d == 0 -> tr("I dag")
            d == 1 -> tr("I morgen")
            d <= 45 -> tr("Om {0} dage", d)
            d < 365 -> tr("Om {0} mdr.", monthsBetweenDates(today, date).coerceAtLeast(1))
            else -> format(date)
        }
    }

    /** Til garantier og dokumenters udløb. */
    fun expiryText(date: LocalDate, today: LocalDate): String {
        val d = daysBetween(today, date)
        return when {
            d == -1 -> tr("Udløb i går")
            d in -60..-2 -> tr("Udløb for {0} dage siden", -d)
            d < -60 -> tr("Udløb {0}", format(date))
            else -> dueText(date, today)
        }
    }

    fun intervalText(months: Int): String = when {
        months <= 0 -> tr("Engangs")
        months == 1 -> tr("Hver måned")
        months == 12 -> tr("Hvert år")
        months % 12 == 0 -> tr("Hvert {0}. år", months / 12)
        else -> tr("Hver {0}. måned", months)
    }

    fun greeting(hour: Int): String = when (hour) {
        in 5..9 -> tr("Godmorgen")
        in 10..11 -> tr("God formiddag")
        in 12..17 -> tr("God eftermiddag")
        else -> tr("Godaften")
    }
}

/** Noget der kræver opmærksomhed snart. 'days' er dage til frist (negativ = overskredet). */
sealed interface Attention {
    val days: Int
}

data class TaskAttention(val task: Task, override val days: Int) : Attention
data class ItemAttention(val item: Item, override val days: Int) : Attention

data class TaskGroups(
    val overdue: List<Task>,
    val soon: List<Task>,
    val later: List<Task>,
    val undated: List<Task>,
    val done: List<Task>,
)

object Logic {

    fun attention(data: AppData, today: LocalDate, taskWindowDays: Int = 30, itemWindowDays: Int = 60): List<Attention> {
        val out = ArrayList<Attention>()
        for (t in data.tasks) {
            val due = t.due ?: continue
            if (t.done) continue
            val d = Dates.daysBetween(today, due)
            if (d <= taskWindowDays) out.add(TaskAttention(t, d))
        }
        for (i in data.items) {
            val exp = i.expires ?: continue
            if (i.type.expiryLabel == null) continue
            val d = Dates.daysBetween(today, exp)
            if (d <= itemWindowDays) out.add(ItemAttention(i, d))
        }
        return out.sortedWith(compareBy<Attention> { it.days }.thenBy {
            when (it) {
                is TaskAttention -> it.task.title.lowercase()
                is ItemAttention -> it.item.title.lowercase()
            }
        })
    }

    fun overdueTaskCount(data: AppData, today: LocalDate): Int =
        data.tasks.count { !it.done && it.due != null && it.due.isBefore(today) }

    fun expiringItemCount(data: AppData, today: LocalDate, windowDays: Int = 60): Int =
        data.items.count { it.expires != null && it.type.expiryLabel != null && Dates.daysBetween(today, it.expires) <= windowDays }

    fun groupTasks(tasks: List<Task>, today: LocalDate): TaskGroups {
        val active = tasks.filter { !it.done }
        val dated = active.filter { it.due != null }.sortedBy { it.due }
        return TaskGroups(
            overdue = dated.filter { it.due!!.isBefore(today) },
            soon = dated.filter { val d = Dates.daysBetween(today, it.due!!); d in 0..30 },
            later = dated.filter { Dates.daysBetween(today, it.due!!) > 30 },
            undated = active.filter { it.due == null }.sortedBy { it.title.lowercase() },
            done = tasks.filter { it.done }.sortedByDescending { it.history.lastOrNull()?.date ?: DATE_MIN },
        )
    }

    /** Marker en opgave som udført. Gentagne opgaver får ny frist, engangsopgaver lukkes. */
    fun completeTask(task: Task, today: LocalDate, note: String = ""): Task {
        val history = task.history + HistoryEntry(today, note)
        return if (task.intervalMonths > 0) {
            task.copy(history = history, due = today.plusMonths(task.intervalMonths.toLong()), done = false)
        } else {
            task.copy(history = history, done = true)
        }
    }

    // ---- Søgning ----

    private fun tokens(query: String): List<String> =
        query.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }

    fun itemText(i: Item): String = buildString {
        append(i.title).append(' ')
        append(i.room).append(' ')
        append(i.notes).append(' ')
        append(i.supplier).append(' ')
        append(i.model).append(' ')
        append(i.type.label).append(' ')
        for (v in i.values) append(v.key).append(' ').append(v.value).append(' ')
        for (a in i.attachments) append(a.name).append(' ')
    }.lowercase()

    fun taskText(t: Task): String = buildString {
        append(t.title).append(' ').append(t.room).append(' ').append(t.notes).append(' ')
        for (h in t.history) append(h.note).append(' ')
    }.lowercase()

    fun filterItems(items: List<Item>, query: String, type: ItemType?, room: String?): List<Item> {
        val toks = tokens(query)
        return items
            .asSequence()
            .filter { type == null || it.type == type }
            .filter { room == null || it.room == room }
            .filter { i ->
                if (toks.isEmpty()) true else {
                    val text = itemText(i)
                    toks.all { text.contains(it) }
                }
            }
            .sortedBy { it.title.lowercase() }
            .toList()
    }

    fun filterTasks(tasks: List<Task>, query: String): List<Task> {
        val toks = tokens(query)
        if (toks.isEmpty()) return tasks
        return tasks.filter { t ->
            val text = taskText(t)
            toks.all { text.contains(it) }
        }
    }

    /** Antal aktive poster og opgaver pr. rum. */
    fun roomCounts(data: AppData): Map<String, Int> {
        val map = LinkedHashMap<String, Int>()
        for (i in data.items) map[i.room] = (map[i.room] ?: 0) + 1
        for (t in data.tasks) if (!t.done) map[t.room] = (map[t.room] ?: 0) + 1
        return map
    }

    fun recent(items: List<Item>, count: Int): List<Item> = items.sortedByDescending { it.updated }.take(count)

    // ---- Rum ----

    fun renameRoom(data: AppData, from: String, to: String): AppData {
        val name = to.trim()
        if (name.isEmpty() || name == from) return data
        if (data.settings.rooms.any { it.equals(name, ignoreCase = true) }) return data
        return data.copy(
            settings = data.settings.copy(rooms = data.settings.rooms.map { if (it == from) name else it }),
            items = data.items.map { if (it.room == from) it.copy(room = name) else it },
            tasks = data.tasks.map { if (it.room == from) it.copy(room = name) else it },
        )
    }

    fun addRoom(data: AppData, name: String): AppData {
        val n = name.trim()
        if (n.isEmpty() || data.settings.rooms.any { it.equals(n, ignoreCase = true) }) return data
        return data.copy(settings = data.settings.copy(rooms = data.settings.rooms + n))
    }

    /** Fjerner rummet fra listen. Poster beholder deres rum-tekst, så intet går tabt. */
    fun removeRoom(data: AppData, name: String): AppData =
        data.copy(settings = data.settings.copy(rooms = data.settings.rooms.filter { it != name }))

    fun roomUseCount(data: AppData, name: String): Int =
        data.items.count { it.room == name } + data.tasks.count { it.room == name }

    /** Alle rum der skal vises: listen først, derefter rum der kun findes på poster. */
    fun allRooms(data: AppData): List<String> {
        val extra = (data.items.map { it.room } + data.tasks.map { it.room })
            .filter { it.isNotBlank() && it !in data.settings.rooms }
            .distinct()
        return data.settings.rooms + extra
    }
}
