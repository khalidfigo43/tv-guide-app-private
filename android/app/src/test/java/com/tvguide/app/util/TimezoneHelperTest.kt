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
}
