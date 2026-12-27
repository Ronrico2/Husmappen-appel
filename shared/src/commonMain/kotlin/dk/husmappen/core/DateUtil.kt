package dk.husmappen.core

import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.monthsUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** Små hjælpere der giver kotlinx-datetime samme form som java.time, så koden er den samme på Android og iPhone. */

val DATE_MIN: LocalDate = LocalDate(1, 1, 1)
val DATE_MAX: LocalDate = LocalDate(9999, 12, 31)

fun nowMillis(): Long = Clock.System.now().toEpochMilliseconds()

fun todayDate(): LocalDate = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date

fun currentHour(): Int = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).hour

fun LocalDate.plusDays(n: Long): LocalDate = plus(n.toInt(), DateTimeUnit.DAY)
fun LocalDate.plusMonths(n: Long): LocalDate = plus(n.toInt(), DateTimeUnit.MONTH)
fun LocalDate.plusYears(n: Long): LocalDate = plus(n.toInt(), DateTimeUnit.YEAR)
fun LocalDate.isBefore(o: LocalDate): Boolean = this < o
fun LocalDate.isAfter(o: LocalDate): Boolean = this > o
val LocalDate.monthValue: Int get() = monthNumber

fun daysBetweenDates(from: LocalDate, to: LocalDate): Int = from.daysUntil(to)
fun monthsBetweenDates(from: LocalDate, to: LocalDate): Int = from.monthsUntil(to)

/** Dato for et tidspunkt i millisekunder, i telefonens tidszone. */
fun millisToLocalDate(ms: Long, zone: TimeZone = TimeZone.currentSystemDefault()): LocalDate =
    Instant.fromEpochMilliseconds(ms).toLocalDateTime(zone).date

/** Millisekunder fra UTC-midnat, som datovælgeren regner i. */
fun LocalDate.toUtcMidnightMillis(): Long = atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()

private fun LocalDate.atStartOfDayIn(zone: TimeZone): Instant = kotlinx.datetime.LocalDateTime(year, monthNumber, dayOfMonth, 0, 0).toInstant(zone)

fun DayOfWeek.isMonday(): Boolean = this == DayOfWeek.MONDAY

/** Måned (år + måned) som tæller i hele måneder. Bruges til kalenderoversigten. */
data class YearMonthKey(val year: Int, val month: Int) {
    fun plusMonths(n: Int): YearMonthKey {
        val total = year * 12 + (month - 1) + n
        return YearMonthKey(Math_floorDiv(total, 12), Math_floorMod(total, 12) + 1)
    }

    fun monthsUntil(o: YearMonthKey): Int = (o.year * 12 + o.month) - (year * 12 + month)

    companion object {
        fun from(d: LocalDate) = YearMonthKey(d.year, d.monthNumber)
        fun now() = from(todayDate())
    }
}

private fun Math_floorDiv(a: Int, b: Int): Int = if (a >= 0) a / b else -((-a + b - 1) / b)
private fun Math_floorMod(a: Int, b: Int): Int = a - Math_floorDiv(a, b) * b

/** Sprogets dato og månedsnavne kommer fra telefonens egne tabeller. */
expect fun platformFormatDate(d: LocalDate, languageTag: String): String
expect fun platformMonthName(month: Int, languageTag: String, narrow: Boolean): String

/** Telefonens eget sprog som sprogkode, fx "da-DK". */
expect fun deviceLanguageTag(): String

/** Tilfældigt id. */
expect fun randomUuid(): String
