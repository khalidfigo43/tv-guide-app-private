package com.tvguide.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PosterResolverTest {

    @Test
    fun usable_rejectsChannelLogosAndPlaceholders() {
        assertNull(PosterResolver.usable("https://images.tv.osn.com/colossus/images/channel_logos/v3/Cartoon_Network_Arabic_logo.png"))
        assertNull(PosterResolver.usable("https://content.osn.com/bob/channellogo/Alfa-new-logos/Fan_Legacy.png"))
        assertNull(PosterResolver.usable("https://media0106.elcinema.com/blank_photos/150x200.jpg"))
        assertNull(PosterResolver.usable("data:image/png;base64,AAAA"))
        assertNull(PosterResolver.usable("  "))
        assertNull(PosterResolver.usable(null))
    }

    @Test
    fun usable_rejectsKnownChannelLogo() {
        PosterResolver.setKnownLogos(listOf("https://example.com/logos/skynews.png"))
        assertNull(PosterResolver.usable("https://example.com/logos/skynews.png"))
        PosterResolver.setKnownLogos(emptyList())
    }

    @Test
    fun usable_keepsRealPoster() {
        val url = "https://image.tmdb.org/t/p/w500/abc.jpg"
        assertEquals(url, PosterResolver.usable(url))
    }

    @Test
    fun usable_dropsLookedUpPosterOfGenericTitle() {
        val tmdb = "https://image.tmdb.org/t/p/w500/abc.jpg"
        val own = "https://osn-artwork.anghcdn.co/abc.jpg"
        assertNull(PosterResolver.usable(tmdb, "فيلم عربي"))
        assertEquals(own, PosterResolver.usable(own, "الحلقة 23"))
        assertEquals(tmdb, PosterResolver.usable(tmdb, "الفرح"))
    }

    @Test
    fun namesOnlyAKind_isNotTrueForRealTitlesOrNews() {
        listOf("فيلم عربي", "وثائقي", "أفلام أجنبية", "الحلقة 23").forEach { assertTrue(it, PosterResolver.namesOnlyAKind(it)) }
        listOf("الأخبار", "الفرح", "122", "عربي أنا", "حلقة الراقصة").forEach { assertFalse(it, PosterResolver.namesOnlyAKind(it)) }
    }

    @Test
    fun searchableTitle_skipsGenericAndStripsRepeat() {
        assertNull(PosterResolver.searchableTitle("نشرة الأخبار"))
        assertNull(PosterResolver.searchableTitle("موجز الأخبار"))
        listOf("فيلم عربي", "وثائقي", "فيلم وثائقي", "الحلقة 23", "فقرة غنائية").forEach {
            assertNull(it, PosterResolver.searchableTitle(it))
        }
        assertEquals("عربي أنا", PosterResolver.searchableTitle("فيلم عربي أنا"))
        assertEquals("كلينيك", PosterResolver.searchableTitle("كلينيك - إعادة"))
        assertEquals("الاختيار", PosterResolver.searchableTitle("مسلسل الاختيار"))
    }

    @Test
    fun titlesMatch_requiresSameTitle() {
        assertTrue(PosterResolver.titlesMatch("الاختيار", "الإختيار"))
        assertTrue(PosterResolver.titlesMatch("Friends", "friends"))
        assertFalse(PosterResolver.titlesMatch("كلينيك", "The Crew Builds a Vet Clinic"))
        assertFalse(PosterResolver.titlesMatch("كلينيك", null))
    }
}
