package dk.husmappen.notify

import dk.husmappen.core.AppData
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
    fun build(data: AppData, from: LocalDate, days: Int): List<PlannedReminder> {
        if (!data.settings.reminders) return emptyList()
        val out = ArrayList<PlannedReminder>()
        for (offset in 0 until days) {
            val day = from.plusDays(offset.toLong())
            val monday = day.dayOfWeek == DayOfWeek.MONDAY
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
            if (tasks + overdue + items == 0) continue
            val parts = ArrayList<String>()
            if (overdue > 0) parts.add(if (overdue == 1) tr("1 opgave er over tid") else tr("{0} opgaver er over tid", overdue))
            if (tasks > 0) parts.add(if (tasks == 1) tr("1 opgave forfalder snart") else tr("{0} opgaver forfalder snart", tasks))
            if (items > 0) parts.add(if (items == 1) tr("1 garanti eller dokument udløber") else tr("{0} garantier eller dokumenter udløber", items))
            out.add(PlannedReminder(day, parts.joinToString(" · ")))
        }
        return out
    }
}
