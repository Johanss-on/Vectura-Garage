package com.fearmikey.garage.ui.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Formats an epoch-millis timestamp (as stored on entities) for display in the app's current language,
 * e.g. "Jan 5, 2024" (English), "05.01.2024" (German), "5 янв. 2024 г." (Russian). The locale is read on
 * every call so an in-app language change takes effect immediately.
 */
fun Long.toDisplayDate(): String =
    Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate().toDisplayDate()

/** A calendar date in the app language's medium format (see [Long.toDisplayDate]). */
fun LocalDate.toDisplayDate(locale: Locale = Locale.getDefault()): String =
    format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))

/**
 * Whole calendar days from [nowMillis] to [targetMillis] in [zone]: 0 = today, 1 = tomorrow,
 * -1 = yesterday. Counts dates, not 24-hour blocks, so the time of day and DST changes don't
 * shift the result (a document expiring Dec 24 is "11 days" away all of Dec 13).
 */
fun calendarDaysUntil(targetMillis: Long, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
    val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    val target = Instant.ofEpochMilli(targetMillis).atZone(zone).toLocalDate()
    return ChronoUnit.DAYS.between(today, target)
}

private val NHTSA_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ROOT)

/**
 * Parses a date from NHTSA's recalls API. `ReportReceivedDate` in recallsByVehicle is always
 * day/month/year ("26/04/2018"); ISO dates ("2018-04-26", optionally with a time) are accepted too.
 * Null when the text is neither.
 */
fun parseNhtsaDate(raw: String?): LocalDate? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    return try {
        LocalDate.parse(text, NHTSA_DATE)
    } catch (_: DateTimeParseException) {
        try {
            LocalDate.parse(text.take(10))
        } catch (_: DateTimeParseException) {
            null
        }
    }
}

/** An NHTSA date for display in the app's language; text that isn't a date is shown as sent. */
fun formatNhtsaDate(raw: String, locale: Locale = Locale.getDefault()): String =
    parseNhtsaDate(raw)?.toDisplayDate(locale) ?: raw

/**
 * Converts a local epoch-millis timestamp to UTC epoch-millis at start of day in UTC,
 * suitable for initializing Compose's [androidx.compose.material3.rememberDatePickerState].
 */
fun Long.toUtcDatePickerMillis(): Long {
    val localDate = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()
    return localDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
}

/**
 * Converts UTC epoch-millis returned by Compose's [androidx.compose.material3.DatePickerState.selectedDateMillis]
 * back to a local epoch-millis timestamp at start of day in the system default timezone.
 */
fun Long.fromUtcDatePickerMillis(): Long {
    val selectedUtcDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()
    return selectedUtcDate.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
}
