package dk.husmappen.notify

import dk.husmappen.core.AppData
import dk.husmappen.core.Houses
import dk.husmappen.core.ItemAttention
import dk.husmappen.core.Logic
import dk.husmappen.core.TaskAttention
import dk.husmappen.core.plusDays
import dk.husmappen.core.tr
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

/** En påmindelse på en bestemt dag. */
class PlannedReminder(val date: LocalDate, val text: String)

/**
 * Regner ud hvilke dage de næste uger der skal vises en påmindelse, med samme regler som Android bruger:
 * opgaver 7, 1 og 0 dage før, garantier 30 og 7 dage før, og forfaldne ting nævnes om mandagen.
 * iPhone kan ikke køre kode om morgenen af sig selv, så påmindelserne lægges i forvejen.
 */
object ReminderPlan {

    /** Teksterne for en dag, ét punkt pr. hus der har noget. Med flere huse står husets navn foran. */
    fun dayLines(data: AppData, day: LocalDate): List<String> {
        val monday = day.dayOfWeek == DayOfWeek.MONDAY
        val houses = Houses.all(data).filter { data.settings.notifyOtherHouses || it.id == data.houseId }
        val multi = data.others.isNotEmpty()
        return houses.mapNotNull { h ->
            val text = summary(Houses.asData(h), day, monday) ?: return@mapNotNull null
            if (multi) Houses.label(h) + ": " + text else text
        }
    }

    private fun summary(data: AppData, day: LocalDate, monday: Boolean): String? {
        var tasks = 0
        var overdue = 0
        var items = 0
        for (a in Logic.attention(data, day, taskWindowDays = 7, itemWindowDays = 30)) {
            when (a) {
                is TaskAttention -> {
                    if (a.days < 0) {
                        if (monday) overdue++
                    } else if (a.days == 7 || a.days == 1 || a.days == 0) {
                        tasks++
                    }
                }
                is ItemAttention -> {
                    if (a.days == 30 || a.days == 7 || a.days == 0 || (a.days < 0 && monday && a.days > -30)) items++
                }
            }
        }
        if (tasks + overdue + items == 0) return null
        val parts = ArrayList<String>()
        if (overdue > 0) parts.add(if (overdue == 1) tr("1 opgave er over tid") else tr("{0} opgaver er over tid", overdue))
        if (tasks > 0) parts.add(if (tasks == 1) tr("1 opgave forfalder snart") else tr("{0} opgaver forfalder snart", tasks))
        if (items > 0) parts.add(if (items == 1) tr("1 garanti eller dokument udløber") else tr("{0} garantier eller dokumenter udløber", items))
        return parts.joinToString(" · ")
    }

    fun build(data: AppData, from: LocalDate, days: Int): List<PlannedReminder> {
        if (!data.settings.reminders) return emptyList()
        val out = ArrayList<PlannedReminder>()
        for (offset in 0 until days) {
            val day = from.plusDays(offset.toLong())
            val lines = dayLines(data, day)
            if (lines.isNotEmpty()) out.add(PlannedReminder(day, lines.joinToString(" · ")))
        }
        return out
    }
}
