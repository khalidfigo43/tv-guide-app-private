package com.tvguide.app.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.tvguide.app.data.db.TvGuideDatabase
import com.tvguide.app.data.models.Channel
import com.tvguide.app.data.repository.DeltaPayload
import com.tvguide.app.data.repository.RawProgramItem
import com.tvguide.app.data.repository.RawScheduleItem
import com.tvguide.app.data.repository.ScheduleKey
import com.tvguide.app.data.repository.realRating
import com.tvguide.app.util.TimezoneHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** LEGACY mode runs an old SQLite without window functions, like Android 7-10. */
@RunWith(RobolectricTestRunner::class)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
@Config(sdk = [28], application = Application::class)
class TvGuideDatabaseTest {

    private lateinit var db: TvGuideDatabase
    private val channels = mapOf(1L to Channel(id = 1, nameAr = "مجانية"), 2L to Channel(id = 2, nameAr = "مدفوعة", isPaid = true))

    private fun day(offset: Int): String = Calendar.getInstance(TimezoneHelper.BASE_TZ).run {
        add(Calendar.DAY_OF_MONTH, offset)
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimezoneHelper.BASE_TZ }.format(time)
    }

    private fun airing(ch: Long, date: String, start: String, end: String, title: String, pid: String, poster: String? = null) =
        RawScheduleItem(channelId = ch, date = date, startTime = start, endTime = end, title = title, programId = pid, poster = poster, programType = "series")

    @Before
    fun setUp() {
        db = TvGuideDatabase(ApplicationProvider.getApplicationContext())
    }

    @After
    fun tearDown() = db.close()

    /** Guards the test setup: if this stops failing, the tests no longer mimic old phones. */
    @Test(expected = android.database.sqlite.SQLiteException::class)
    fun testSqlite_hasNoWindowFunctions() {
        db.readableDatabase.rawQuery("SELECT ROW_NUMBER() OVER (ORDER BY title) FROM schedules", null).use { it.moveToFirst() }
    }

    @Test
    fun upNext_returnsFirstUpcomingAiringPerChannel() {
        db.applyFullSnapshot(
            listOf(
                airing(1, day(0), "10:00", "11:00", "قديم", "p0"),
                airing(1, day(0), "13:00", "14:00", "التالي", "p1"),
                airing(1, day(0), "15:00", "16:00", "بعده", "p2"),
                airing(2, day(1), "01:00", "02:00", "بكرة", "p3")
            ), null, 200, channels
        )
        val next = db.getUpNextSchedules(day(0), day(1), "12:00")
        assertEquals(listOf("التالي", "بكرة"), next.map { it.title })
    }

    @Test
    fun secondTitle_isStoredAndSearchable() {
        db.applyFullSnapshot(
            listOf(airing(1, day(1), "10:00", "11:00", "To The Arctic", "p1").copy(title_en = "تو ذي أركتيك"), airing(1, day(1), "12:00", "13:00", "الفرح", "p2")),
            null, 200, channels
        )
        assertEquals("تو ذي أركتيك", db.secondTitle("To The Arctic"))
        assertNull(db.secondTitle("الفرح"))
    }

    @Test
    fun channelSchedule_hasOneRowPerAiring_whenProgramsShareATitle() {
        db.applyFullSnapshot(
            listOf(
                airing(1, day(0), "10:00", "11:00", "نفس الاسم", "a", "https://img.example/a.jpg"),
                airing(1, day(0), "12:00", "13:00", "نفس الاسم", "b", "https://img.example/b.jpg")
            ), mapOf("x" to RawProgramItem(programId = "c", title = "نفس الاسم")), 200, channels
        )
        assertEquals(2, db.getChannelFullSchedule(1).size)
        assertEquals(2, db.getShowAirings("a", "نفس الاسم").size)
    }

    @Test
    fun delta_deletesReplacesPrunesAndStoresPrograms() {
        db.applyFullSnapshot(
            listOf(
                airing(1, day(-9), "10:00", "11:00", "منتهي", "old"),
                airing(1, day(1), "10:00", "11:00", "ملغي", "gone"),
                airing(1, day(1), "12:00", "13:00", "متغير", "before")
            ), null, 200, channels
        )
        val poster = "https://img.example/new.jpg"
        assertTrue(
            db.applyDelta(
                DeltaPayload(
                    version = 201, previousVersion = 200,
                    added = listOf(airing(1, day(1), "14:00", "15:00", "جديد", "new", poster)),
                    updated = listOf(airing(1, day(1), "12:00", "13:00", "بديل", "after")),
                    deleted = listOf(ScheduleKey(1, day(1), "10:00"))
                ), channels
            )
        )
        val rows = db.getChannelFullSchedule(1)
        assertEquals(listOf("بديل", "جديد"), rows.map { it.title })
        assertEquals(poster, rows.last().poster)
        assertEquals(201, db.getLocalVersion())
        assertNull("a replaced program has no airings left", db.getShowByIdOrProgramId(null, "before", null))
    }

    @Test
    fun shows_useUpcomingAiringOnAVisibleChannel() {
        db.applyFullSnapshot(
            listOf(
                airing(1, day(-1), "10:00", "11:00", "مسلسل", "s"),
                airing(2, day(1), "09:00", "10:00", "مسلسل", "s"),
                airing(1, day(2), "20:00", "21:00", "مسلسل", "s"),
                airing(1, day(-1), "12:00", "13:00", "خلص", "ended")
            ), null, 200, channels
        )
        val free = db.getShows("series", null, includePaid = false, excludedChannelIds = setOf(2L))
        assertEquals(listOf("مسلسل"), free.map { it.title })
        assertEquals(1L to day(2), free.single().nearestChannelId to free.single().nearestDate)
        assertEquals(2L, db.getShows("series", null, includePaid = true).single().nearestChannelId)
        assertEquals(1, db.getShows(null, "خلص", includePaid = true).size)
    }

    @Test
    fun smallOrPosterlessDatabase_isNotReplacedByBundledCopy() {
        db.applyFullSnapshot(listOf(airing(1, day(-20), "10:00", "11:00", "وحيد", "p")), null, 200, channels)
        db.close()
        db = TvGuideDatabase(ApplicationProvider.getApplicationContext())
        assertEquals(200, db.getLocalVersion())
        assertEquals(1, db.getChannelFullSchedule(1).size)
    }

    @Test
    fun userChoices_surviveDatabaseReplacement() {
        db.applyFullSnapshot(listOf(airing(1, day(1), "10:00", "11:00", "عمل", "w")), null, 200, channels)
        db.hideShow("مخفي")
        db.updateShowCategory(null, "عمل", "movie")
        db.copyPreloadedDatabaseIfNeeded(force = true)
        assertTrue("مخفي" in db.getHiddenShows())
        db.applyFullSnapshot(listOf(airing(1, day(1), "10:00", "11:00", "عمل", "w")), null, 201, channels)
        assertEquals("movie", db.getChannelFullSchedule(1).single().programType)
    }

    @Test
    fun userCategory_survivesFullAndDeltaSync() {
        val rows = listOf(airing(1, day(1), "10:00", "11:00", "عمل", "w"))
        db.applyFullSnapshot(rows, null, 200, channels)
        assertTrue(db.updateShowCategory(null, "عمل", "movie"))
        db.applyFullSnapshot(rows, null, 201, channels)
        assertEquals(listOf("عمل"), db.getShows("movie", null, includePaid = true).map { it.title })
        db.applyDelta(DeltaPayload(version = 202, added = listOf(airing(1, day(2), "10:00", "11:00", "عمل", "w"))), channels)
        assertEquals(listOf("movie", "movie"), db.getChannelFullSchedule(1).map { it.programType })
    }

    @Test
    fun favoriteShow_isRemembered() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        assertTrue(com.tvguide.app.util.UserSettingsManager(context).toggleFavoriteShow("عمل"))
        assertTrue(com.tvguide.app.util.UserSettingsManager(context).isFavoriteShow("عمل"))
        assertEquals(false, com.tvguide.app.util.UserSettingsManager(context).toggleFavoriteShow("عمل"))
    }

    @Test
    fun realRating_keepsOnlyScores() {
        assertEquals("8.1", realRating("8.1"))
        listOf(null, "", "PG", "FAM", "18", "0", "7.5").forEach { assertNull(realRating(it)) }
    }
}
