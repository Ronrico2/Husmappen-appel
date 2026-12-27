package dk.husmappen.core

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

/** Hvor ofte sikkerhedskopien sendes automatisk på mail. [code] gemmes i indstillingerne. */
enum class BackupSchedule(val code: Int, private val labelKey: String, val days: Int, val months: Int) {
    OFF(0, "Fra", 0, 0),
    DAILY(1, "Hver dag", 1, 0),
    WEEKLY(2, "Hver uge", 7, 0),
    BIWEEKLY(3, "Hver 2. uge", 14, 0),
    FOUR_WEEKS(4, "Hver 4. uge", 28, 0),
    QUARTERLY(5, "Hver 3. måned", 0, 3),
    HALF_YEAR(6, "Hver 6. måned", 0, 6);

    val label: String get() = tr(labelKey)

    val active: Boolean get() = this != OFF

    /** Første dag hvor næste kopi skal sendes, når den sidste blev sendt på [last]. */
    fun nextDate(last: LocalDate): LocalDate = last.plusDays(days.toLong()).plusMonths(months.toLong())

    /** Sandt hvis en kopi skal sendes nu. Aldrig sendt (last = 0) betyder altid forfalden. */
    fun isDue(lastMs: Long, nowMs: Long, zone: TimeZone = TimeZone.currentSystemDefault()): Boolean {
        if (!active) return false
        if (lastMs <= 0L) return true
        val last = millisToLocalDate(lastMs, zone)
        val today = millisToLocalDate(nowMs, zone)
        return !nextDate(last).isAfter(today)
    }

    companion object {
        fun fromCode(code: Int): BackupSchedule = values().firstOrNull { it.code == code } ?: OFF
    }
}
