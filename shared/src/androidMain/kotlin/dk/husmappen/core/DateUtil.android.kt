package dk.husmappen.core

import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID
import kotlinx.datetime.LocalDate

actual fun platformFormatDate(d: LocalDate, languageTag: String): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .withLocale(Locale.forLanguageTag(languageTag))
        .format(java.time.LocalDate.of(d.year, d.monthNumber, d.dayOfMonth))

actual fun platformMonthName(month: Int, languageTag: String, narrow: Boolean): String =
    java.time.Month.of(month).getDisplayName(
        if (narrow) TextStyle.NARROW else TextStyle.FULL_STANDALONE,
        Locale.forLanguageTag(languageTag),
    )

actual fun deviceLanguageTag(): String = Locale.getDefault().toLanguageTag()

actual fun randomUuid(): String = UUID.randomUUID().toString()
