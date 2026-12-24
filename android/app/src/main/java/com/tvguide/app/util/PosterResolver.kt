package com.tvguide.app.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.tvguide.app.data.db.TvGuideDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Multi-tiered poster resolver for Android TV Guide.
 *
 * Ordered from strongest to weakest:
 * Tier 1: Existing high-resolution TMDB or source artwork in database.
 * Tier 2: TMDB Arabic Search API (Movies & Series with Arabic titles).
 * Tier 3: TMDB Global Search API (English / Foreign / Translated titles).
 * Tier 4: TVMaze Search API (International TV series & syndication).
 * Tier 5: Wikipedia Pageimages API (Arabic/English cultural shows & theatrical plays).
 * Tier 6: Official Channel Logo (Guaranteed crisp fallback — never an empty card).
 */
object PosterResolver {
    // Injected at build time from local.properties / env (TMDB_API_KEY). Empty = TMDB tier skipped.
    private val TMDB_API_KEY: String = com.tvguide.app.BuildConfig.TMDB_API_KEY

    private val client = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    // Thread-safe in-memory cache to prevent redundant network lookups
    private val memoryCache = ConcurrentHashMap<String, String>()

    @Volatile
    private var dbInstance: TvGuideDatabase? = null

    fun setDatabase(db: TvGuideDatabase?) {
        dbInstance = db
    }

    // Every channel logo we know about. A program "poster" equal to one of these is a
    // channel logo stored under a shared title, so it would show the wrong channel's logo.
    @Volatile
    private var knownLogos: Set<String> = emptySet()

    fun setKnownLogos(logos: Collection<String>) {
        knownLogos = logos.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    /**
     * Returns [url] only if it is a real program image. Rejects blanks, data URIs,
     * placeholder images and channel logos (those come from the airing's own channel).
     */
    fun usable(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val u = url.trim()
        val l = u.lowercase()
        if (!l.startsWith("http")) return null
        if ("blank_photos" in l || "channel_logo" in l || "channellogo" in l) return null
        if (u in knownLogos) return null
        return u
    }

    /** Like [usable], but also drops a poster that was looked up by a title naming no particular show. */
    fun usable(url: String?, title: String?): String? {
        val u = usable(url) ?: return null
        val lookedUp = "image.tmdb.org" in u || "tvmaze.com" in u || "wikimedia.org" in u
        if (lookedUp && title != null && searchableTitle(title) == null) return null
        return u
    }

    // Titles too generic to search for: any match would be a random picture.
    private val GENERIC_TITLE = Regex(
        "^(?:نشر[ةه]|موجز|اخبار|أخبار|الأخبار|الاخبار|عناوين|حصاد|تغطي[ةه]|بث مباشر|مباشر|فاصل|قرآن|القرآن|اذان|أذان|news|bulletin|headlines|live)",
        RegexOption.IGNORE_CASE
    )
    // A kind of programme or an episode number on its own ("فيلم عربي", "الحلقة 23").
    private val GENERIC_NAME = Regex("^(?:(?:ال)?حلقة\\s*\\d+|عربي|عربية|أجنبي|اجنبي|أجنبية|هندي|تركي|وثائقي|وثائقية|كوميدي|قصير|دراما|عادي|ديني|دينية|غنائي|غنائية|تلفزيوني|متنوع|متنوعة|منوعات|كرتون|فقرة غنائية|فترة دينية)$")
    private val KIND_PREFIX = Regex("^(?:مسلسل|فيلم|أفلام|برنامج|مسرحية|عرض|سهرة)\\s+")
    private val REPEAT_SUFFIX = Regex("\\s*[-–(\\[]\\s*(?:إعاد[ةه]|اعاد[ةه]|repeat|rerun)\\s*[)\\]]?\\s*$", RegexOption.IGNORE_CASE)

    private fun withoutKindPrefix(title: String): String =
        title.replace(REPEAT_SUFFIX, "").trim().replace(KIND_PREFIX, "").trim()

    /** The source did not name the programme: "فيلم عربي", "وثائقي", "الحلقة 23". */
    fun namesOnlyAKind(title: String): Boolean = GENERIC_NAME.matches(withoutKindPrefix(title))

    internal fun searchableTitle(title: String): String? {
        val t = withoutKindPrefix(title)
        if (t.length < 3) return null
        if (GENERIC_TITLE.containsMatchIn(t) || GENERIC_NAME.matches(t)) return null
        return t
    }

    /** True when a search hit's title is the same show as [query], not just a fuzzy neighbour. */
    internal fun titlesMatch(query: String, candidate: String?): Boolean {
        if (candidate.isNullOrBlank()) return false
        val a = ArabicSearchHelper.normalizeArabic(query.lowercase()).replace(Regex("[^\\p{L}\\p{N}]"), "")
        val b = ArabicSearchHelper.normalizeArabic(candidate.lowercase()).replace(Regex("[^\\p{L}\\p{N}]"), "")
        if (a.isEmpty() || b.isEmpty()) return false
        return a == b
    }

    fun getCached(title: String): String? {
        val clean = ArabicSearchHelper.normalizeArabic(title.trim().lowercase())
        return if (clean.isNotBlank()) memoryCache[clean] else null
    }

    suspend fun resolvePoster(
        title: String,
        existingPoster: String? = null,
        channelLogo: String? = null
    ): String? = withContext(Dispatchers.IO) {
        // 1. Tier 1: Existing poster
        usable(existingPoster, title)?.takeIf { it != channelLogo }?.let { return@withContext it }

        val clean = ArabicSearchHelper.normalizeArabic(title.trim().lowercase())
        if (clean.isBlank()) return@withContext channelLogo

        memoryCache[clean]?.let { return@withContext it }

        // Generic titles (news, live, ...) would match a random picture: keep the channel logo.
        val queryTitle = searchableTitle(title) ?: return@withContext channelLogo

        // 2. Tier 2: TMDB Arabic Search (ar-SA)
        val tmdbAr = searchTmdb(queryTitle, "ar-SA")
        if (!tmdbAr.isNullOrBlank()) {
            cacheAndPersist(clean, title, tmdbAr)
            return@withContext tmdbAr
        }

        // 3. Tier 3: TMDB Global Search (en-US / no language filter)
        val tmdbGlobal = searchTmdb(queryTitle, "en-US")
        if (!tmdbGlobal.isNullOrBlank()) {
            cacheAndPersist(clean, title, tmdbGlobal)
            return@withContext tmdbGlobal
        }

        // 4. Tier 4: TVMaze API Search (TV Series)
        val tvmaze = searchTvMaze(queryTitle)
        if (!tvmaze.isNullOrBlank()) {
            cacheAndPersist(clean, title, tvmaze)
            return@withContext tvmaze
        }

        // 5. Tier 5: Wikipedia Pageimages API
        val wiki = searchWikipedia(queryTitle)
        if (!wiki.isNullOrBlank()) {
            cacheAndPersist(clean, title, wiki)
            return@withContext wiki
        }

        // 6. Tier 6: the airing's own channel logo. Not cached: the same title can air
        // on other channels, which must show their own logo.
        channelLogo
    }

    private fun cacheAndPersist(cacheKey: String, originalTitle: String, posterUrl: String) {
        memoryCache[cacheKey] = posterUrl
        try {
            dbInstance?.updatePosterForTitle(originalTitle, posterUrl)
        } catch (_: Exception) {}
    }

    private fun searchTmdb(title: String, language: String): String? {
        if (TMDB_API_KEY.isBlank()) return null
        return try {
            val q = URLEncoder.encode(title, "UTF-8")
            val url = "https://api.themoviedb.org/3/search/multi?api_key=$TMDB_API_KEY&query=$q&language=$language"
            val req = Request.Builder().url(url).build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string() ?: return null
                    val json = JSONObject(body)
                    val results = json.optJSONArray("results") ?: return null
                    for (i in 0 until results.length()) {
                        val item = results.getJSONObject(i)
                        val names = listOf("title", "name", "original_title", "original_name").map { item.optString(it) }
                        if (names.none { titlesMatch(title, it) }) continue
                        val p = item.optString("poster_path")
                        if (!p.isNullOrBlank() && p != "null") {
                            return "https://image.tmdb.org/t/p/w500$p"
                        }
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun searchTvMaze(title: String): String? {
        return try {
            val q = URLEncoder.encode(title, "UTF-8")
            val url = "https://api.tvmaze.com/singlesearch/shows?q=$q"
            val req = Request.Builder().url(url).build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string() ?: return null
                    val json = JSONObject(body)
                    if (!titlesMatch(title, json.optString("name"))) return null
                    val imageObj = json.optJSONObject("image")
                    val original = imageObj?.optString("original") ?: imageObj?.optString("medium")
                    if (!original.isNullOrBlank() && original != "null") {
                        return original
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun searchWikipedia(title: String): String? {
        return try {
            val q = URLEncoder.encode(title, "UTF-8")
            val url = "https://ar.wikipedia.org/w/api.php?action=query&titles=$q&prop=pageimages&format=json&pithumbsize=500"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "TvGuideApp/1.0 (contact@tvguide.app)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string() ?: return null
                    val json = JSONObject(body)
                    val query = json.optJSONObject("query") ?: return null
                    val pages = query.optJSONObject("pages") ?: return null
                    val keys = pages.keys()
                    while (keys.hasNext()) {
                        val pageObj = pages.getJSONObject(keys.next())
                        val thumb = pageObj.optJSONObject("thumbnail")
                        val src = thumb?.optString("source")
                        if (!src.isNullOrBlank() && src != "null") {
                            return src
                        }
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }
}

/**
 * Composable helper to remember and dynamically resolve show/movie posters.
 * Instantly renders existing poster or channel logo (no dark blank screen),
 * then updates asynchronously if a high-res poster is found.
 */
@Composable
fun rememberResolvedPoster(
    title: String,
    initialPoster: String?,
    channelLogo: String?
): String? {
    var posterState by remember(title, initialPoster, channelLogo) {
        val immediate = PosterResolver.usable(initialPoster, title)?.takeIf { it != channelLogo }
            ?: PosterResolver.getCached(title)
            ?: channelLogo
        mutableStateOf(immediate)
    }

    LaunchedEffect(title, initialPoster, channelLogo) {
        val cached = PosterResolver.getCached(title)
        if (cached != null) {
            posterState = cached
        } else if (posterState == null || posterState == channelLogo) {
            val resolved = PosterResolver.resolvePoster(title, initialPoster, channelLogo)
            if (!resolved.isNullOrBlank()) {
                posterState = resolved
            }
        }
    }

    return posterState
}

