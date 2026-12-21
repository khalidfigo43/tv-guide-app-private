package com.tvguide.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReminderManagerTest {

    @Test
    fun parsesBaseTimeAsCairoWinterTime() {
        // 2026-12-22 20:00 Cairo (UTC+2 in winter) == 2026-12-22 18:00 UTC
        assertEquals(1797962400000L, ReminderManager.parseBaseDatetime("2026-12-22T20:00:00"))
    }

    @Test
    fun keepsDateWhenShowIsOnAnotherDay() {
        val today = ReminderManager.parseBaseDatetime("2026-12-22T20:00:00")!!
        val tomorrow = ReminderManager.parseBaseDatetime("2026-12-23T20:00:00")!!
        assertEquals(24 * 60 * 60 * 1000L, tomorrow - today)
    }

    @Test
    fun rejectsMalformedDatetime() {
        assertNull(ReminderManager.parseBaseDatetime("20:00"))
        assertNull(ReminderManager.parseBaseDatetime(""))
    }

    @Test
    fun requestCodesDifferPerOffsetAndShow() {
        val a = "12_2026-12-22T20:00:00"
        val b = "12_2026-12-22T21:00:00"
        assertNotEquals(ReminderManager.requestCode(a, 1), ReminderManager.requestCode(a, 2))
        assertNotEquals(ReminderManager.requestCode(a, 1), ReminderManager.requestCode(b, 1))
    }
}
