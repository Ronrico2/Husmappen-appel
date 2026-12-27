package dk.husmappen.core

import kotlinx.datetime.LocalDate
import platform.Foundation.NSCalendar
import platform.Foundation.NSDateComponents
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSLocale
import platform.Foundation.NSUUID
import platform.Foundation.preferredLanguages

private fun localeFor(tag: String): NSLocale = NSLocale(localeIdentifier = tag.replace('-', '_'))

actual fun platformFormatDate(d: LocalDate, languageTag: String): String {
    val comps = NSDateComponents()
    comps.year = d.year.toLong()
    comps.month = d.monthNumber.toLong()
    comps.day = d.dayOfMonth.toLong()
    comps.hour = 12
    val date = NSCalendar.currentCalendar.dateFromComponents(comps) ?: return d.toString()
    val f = NSDateFormatter()
    f.locale = localeFor(languageTag)
    f.dateStyle = NSDateFormatterMediumStyle
    f.timeStyle = NSDateFormatterNoStyle
    return f.stringFromDate(date)
}

actual fun platformMonthName(month: Int, languageTag: String, narrow: Boolean): String {
    val f = NSDateFormatter()
    f.locale = localeFor(languageTag)
    val names = if (narrow) f.veryShortStandaloneMonthSymbols else f.standaloneMonthSymbols
    return (names.getOrNull(month - 1) as? String) ?: month.toString()
}

actual fun deviceLanguageTag(): String = (NSLocale.preferredLanguages.firstOrNull() as? String) ?: "da"

actual fun randomUuid(): String = NSUUID().UUIDString().lowercase()
