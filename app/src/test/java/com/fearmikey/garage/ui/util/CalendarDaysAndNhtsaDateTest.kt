package com.fearmikey.garage.ui.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

class CalendarDaysAndNhtsaDateTest {

    private val chicago = ZoneId.of("America/Chicago")

    private fun at(y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0, zone: ZoneId = chicago) =
        LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `a document expiring Dec 24 is 11 days away all of Dec 13`() {
        val expiration = at(2026, 12, 24)
        for (hour in listOf(0, 9, 13, 23)) {
            assertEquals("hour $hour", 11L, calendarDaysUntil(expiration, at(2026, 12, 13, hour, 30), chicago))
        }
        // The old 24-hour-block count said 10 for this case.
        assertEquals(10L, java.util.concurrent.TimeUnit.MILLISECONDS.toDays(expiration - at(2026, 12, 13, 13)))
    }

    @Test
    fun `today, tomorrow and past dates`() {
        val now = at(2026, 12, 13, 18)
        assertEquals(0L, calendarDaysUntil(at(2026, 12, 13), now, chicago))
        assertEquals(1L, calendarDaysUntil(at(2026, 12, 14, 23, 59), now, chicago))
        assertEquals(-1L, calendarDaysUntil(at(2026, 12, 12, 23, 59), now, chicago))
        assertEquals(-30L, calendarDaysUntil(at(2026, 11, 13), now, chicago))
    }

    @Test
    fun `daylight saving changes don't shift the count`() {
        // Spring forward (Mar 8, 2026: a 23-hour day) and fall back (Nov 1, 2026: a 25-hour day).
        assertEquals(2L, calendarDaysUntil(at(2026, 3, 9), at(2026, 3, 7, 23, 30), chicago))
        assertEquals(1L, calendarDaysUntil(at(2026, 3, 9), at(2026, 3, 8, 0, 30), chicago))
        assertEquals(2L, calendarDaysUntil(at(2026, 11, 2), at(2026, 10, 31, 0, 30), chicago))
        assertEquals(1L, calendarDaysUntil(at(2026, 11, 2), at(2026, 11, 1, 23, 30), chicago))
    }

    @Test
    fun `nhtsa report dates are day first`() {
        assertEquals(LocalDate.of(2019, 3, 6), parseNhtsaDate("06/03/2019"))
        assertEquals(LocalDate.of(2018, 4, 26), parseNhtsaDate("26/04/2018"))
        assertEquals(LocalDate.of(2018, 4, 26), parseNhtsaDate(" 2018-04-26T00:00:00 "))
        assertNull(parseNhtsaDate("04/26/2018")) // month 26 doesn't exist: not silently swapped
        assertNull(parseNhtsaDate("soon"))
        assertNull(parseNhtsaDate(""))
        assertNull(parseNhtsaDate(null))
    }

    @Test
    fun `nhtsa dates display in the app language's medium format`() {
        assertEquals("Mar 6, 2019", formatNhtsaDate("06/03/2019", Locale.US))
        assertEquals("Apr 26, 2018", formatNhtsaDate("26/04/2018", Locale.US))
        assertEquals("26.04.2018", formatNhtsaDate("26/04/2018", Locale.GERMANY))
        assertEquals("not a date", formatNhtsaDate("not a date", Locale.US))
    }
}
