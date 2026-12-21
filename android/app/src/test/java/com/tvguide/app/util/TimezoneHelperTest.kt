package com.tvguide.app.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.TimeZone

class TimezoneHelperTest {
    private val winter = 1797962400000L // 2026-12-22 18:00 UTC
    private val summer = 1784736000000L // 2026-07-22 16:00 UTC

    @Test
    fun riyadhIsOneHourAheadOfCairoInWinter() {
        assertEquals(1, TimezoneHelper.offsetFromBaseHours(TimeZone.getTimeZone("Asia/Riyadh"), winter))
    }

    @Test
    fun riyadhMatchesCairoDuringEgyptianSummerTime() {
        assertEquals(0, TimezoneHelper.offsetFromBaseHours(TimeZone.getTimeZone("Asia/Riyadh"), summer))
    }

    @Test
    fun cairoHasZeroOffset() {
        assertEquals(0, TimezoneHelper.offsetFromBaseHours(TimeZone.getTimeZone("Africa/Cairo"), winter))
    }

    @Test
    fun shiftDateMovesToNextDayAfterMidnight() {
        // 23:30 Cairo shown in Riyadh (+1) is 00:30 the next day
        assertEquals("2026-12-23", TimezoneHelper.shiftDate("2026-12-22", "23:30", 1))
    }

    @Test
    fun shiftDateMovesToPreviousDayBeforeMidnight() {
        // 00:30 Cairo shown in Algiers (-1) is 23:30 the previous day, also across months
        assertEquals("2026-11-30", TimezoneHelper.shiftDate("2026-12-01", "00:30", -1))
    }

    @Test
    fun shiftDateKeepsDateWithinSameDay() {
        assertEquals("2026-12-22", TimezoneHelper.shiftDate("2026-12-22", "20:00", 1))
        assertEquals("2026-12-22", TimezoneHelper.shiftDate("2026-12-22", "20:00", 0))
    }

    @Test
    fun adjustTimeUsesAsciiDigits() {
        val saved = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale("ar", "EG"))
            assertEquals("21:05", TimezoneHelper.adjustTime("20:05", 1))
        } finally {
            java.util.Locale.setDefault(saved)
        }
    }

    @Test
    fun baseDatetimeAcceptsMinutesOrSeconds() {
        assertEquals(winter, TimezoneHelper.baseDatetimeToMillis("2026-12-22T20:00:00"))
        assertEquals(winter, TimezoneHelper.baseDatetimeToMillis("2026-12-22T20:00"))
    }
}
