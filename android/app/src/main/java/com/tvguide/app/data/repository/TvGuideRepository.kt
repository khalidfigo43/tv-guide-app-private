package com.tvguide.app.data.repository

import com.tvguide.app.util.PosterResolver

import android.content.Context
import com.tvguide.app.data.classifier.CanonicalContentType
import com.tvguide.app.data.classifier.ContentClassifier
import com.tvguide.app.data.db.TvGuideDatabase
import com.tvguide.app.data.models.*
import com.tvguide.app.util.ArabicSearchHelper
import com.tvguide.app.util.TimezoneHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Serializable
data class RawScheduleItem(
    val channelId: Long? = null,
    val channelName: String? = null,
    val channelLogo: String? = null,
    val title: String? = null,
    val title_en: String? = null,
    val date: String? = null,
    val startTime: String? = null,
    val endTime: String? = null,
    val poster: String? = null,
    val overview: String? = null,
    val programType: String? = "movie",
    val rating: String? = null,
    val cast: List<CastMember> = emptyList(),
    val is_paid: Boolean = false,
    val programId: String? = null
)

@Serializable
data class RawProgramItem(
    val programId: String? = null,
    val title: String? = null,
    val title_en: String? = null,
    val programType: String? = "movie",
    val poster: String? = null,
    val overview: String? = null,
    val rating: String? = null,
    val cast: List<CastMember> = emptyList()
)

@Serializable
data class ScheduleKey(
    val channelId: Long = 0L,
    val date: String = "",
    val startTime: String = ""
)

@Serializable
data class DeltaPayload(
    val version: Int = 0,
    val previousVersion: Int = 0,
    val generatedAt: String = "",
    val added: List<RawScheduleItem> = emptyList(),
    val updated: List<RawScheduleItem> = emptyList(),
    val deleted: List<ScheduleKey> = emptyList()
)

@Serializable
data class RemoteMetadata(
    val version: Int = 0,
    val previousVersion: Int = 0,
    val generatedAt: String = "",
    val delta: RemoteDeltaInfo? = null
)

@Serializable
data class RemoteDeltaInfo(
    val availableFrom: Int = 0,
    val url: String = ""
)

/** FAILED means the server could not be reached or its data not applied, not "nothing new". */
enum class SyncResult { UPDATED, UP_TO_DATE, FAILED }

data class IndexedChannel(
    val id: Long,
    val nameNorm: String,
    val nameEnNorm: String,
    val categoryNorm: String,
    val isPaid: Boolean,
    val channel: Channel
)

/**
 * The rating only if it is a real score. Sources also send age ratings ("PG", "FAM") in this
 * field, and "7.5" is the placeholder older data used when no score was known.
 */
internal fun realRating(raw: String?): String? {
    val value = raw?.trim() ?: return null
    val score = value.toDoubleOrNull() ?: return null
    return value.takeIf { score > 0.0 && score <= 10.0 && value != "7.5" }
}

class TvGuideRepository(
    private val context: Context? = null,
) {
    companion object {
        private const val RELEASES_BASE = "https://raw.githubusercontent.com/khalidfigo43/tv-guide-releases/main/data"

        @Volatile
        private var instance: TvGuideRepository? = null

        /**
         * One repository (and one SQLite helper) per process, shared by the UI and the
         * background worker, so they never write the database at the same time.
         */
        fun getInstance(context: Context): TvGuideRepository =
            instance ?: synchronized(this) {
                instance ?: TvGuideRepository(context.applicationContext).also { instance = it }
            }

        private val syncMutex = kotlinx.coroutines.sync.Mutex()

        private val httpClient: okhttp3.OkHttpClient by lazy {
            okhttp3.OkHttpClient.Builder()
                .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(25, java.util.concurrent.TimeUnit.SECONDS)
                .build()
        }
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
    val database: TvGuideDatabase? = context?.let { TvGuideDatabase(it) }
    val userSettings: com.tvguide.app.util.UserSettingsManager? = context?.let { com.tvguide.app.util.UserSettingsManager(it) }

    init {
        com.tvguide.app.util.PosterResolver.setDatabase(database)
    }

    private var cachedChannels: List<Channel> = emptyList()
    private var channelMap: Map<Long, Channel> = emptyMap()
    private var paidChannelIds: Set<Long> = emptySet()
    private var indexedChannels: List<IndexedChannel> = emptyList()

    private var isLoaded: Boolean = false

    var liveUpdateUrl: String = "$RELEASES_BASE/schedules.json"

    fun isPermanentlyDeletedChannel(id: Long, name: String?): Boolean {
        if (id in setOf(91L, 179L, 196L, 200L, 203L, 204L, 216L, 217L, 234L, 235L, 236L, 238L, 239L, 240L, 241L, 250L, 251L, 252L, 253L, 254L, 255L, 256L, 257L, 258L, 259L, 260L)) return true
        if (name.isNullOrBlank()) return false
        val n = name.lowercase().trim()
        return n.contains("kapatid") ||
               n.contains("rfm tv") ||
               n.contains("mcm top") ||
               n.contains("dzmm") ||
               n.contains("teleradyo") ||
               n.contains("mor global") ||
               n.contains("rt english") ||
               n.contains("rt arabic") ||
               n.contains("روسيا اليوم") ||
               n.contains("cinemo") ||
               n.contains("gma pinoy") ||
               n.contains("gma life") ||
               n.contains("padel") ||
               n.contains("stv1") ||
               n.contains("stv 1") ||
               n.contains("تلفزيون البحرين") ||
               n.contains("bahrain tv") ||
               n == "anc"
    }

    fun isIgnoredChannel(id: Long, name: String?): Boolean {
        return isEsportsChannelName(name) || isPermanentlyDeletedChannel(id, name)
    }

    fun isEsportsChannelName(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        val n = name.lowercase()
        return n.contains("esport") ||
               n.contains("e-sport") ||
               n.contains("eclutch") ||
               n.contains("gametoon") ||
               n.contains("ginx") ||
               n.contains("gaming") ||
               n.contains("العاب إلكترونية") ||
               n.contains("رياضات إلكترونية") ||
               n.contains("ألعاب إلكترونية")
    }

    fun isGenericOrUnnamedShow(title: String?): Boolean {
        if (title.isNullOrBlank() || com.tvguide.app.util.TitleRules.isUnnamed(title)) return true
        val norm = ArabicSearchHelper.normalizeArabic(title.trim().lowercase())
        if (norm == "برنامج تلفزيوني" || norm == "برنامج تليفزيوني" || norm == "برنامج" || norm == "منوعات" || norm == "عرض") return true
        if (norm.startsWith("برامج ") || norm.startsWith("برنامج ") || norm.startsWith("فقره ") || norm.startsWith("فقرة ")) return true
        if (norm.contains("بث ليلي") || norm.contains("فترة بث") || norm.contains("فتره بث") || norm.contains("اعادة برامج") || norm.contains("إعادة برامج") || norm.contains("اعادة دراما")) return true
        return false
    }

    /** News, sport, talk, religion, cooking...: never a movie or series, whatever the data says. */
    private fun looksLikeNonFiction(title: String?): Boolean {
        val normTit = ArabicSearchHelper.normalizeArabic((title ?: "").lowercase().trim())
        val isNegative = normTit.contains("اخبار") || normTit.contains("أخبار") || normTit.contains("نشره") ||
                normTit.contains("نشرة") || normTit.contains("موجز") || normTit.contains("مباراه") || normTit.contains("مباراة") ||
                normTit.contains("الدوري") || normTit.contains("كاس") || normTit.contains("كأس") || normTit.contains("بطولة") ||
                normTit.contains("بطوله") || normTit.contains("رياضة") || normTit.contains("رياضه") || normTit.contains("قران") ||
                normTit.contains("قرآن") || normTit.contains("اذان") || normTit.contains("أذان") || normTit.contains("صلاه") ||
                normTit.contains("صلاة") || normTit.contains("صباح الخير") || normTit.contains("صباح الورد") || normTit.contains("صباحك") ||
                normTit.contains("احلي اكله") || normTit.contains("أحلى أكلة") || normTit.contains("مطبخ") || normTit.contains("الشيف") ||
                normTit.contains("90 دقيقة") || normTit.contains("90 دقيقه") || normTit.contains("الحكاية") || normTit.contains("الحكايه") ||
                normTit.contains("معكم منى الشاذلي") || normTit.contains("كل يوم") || normTit.contains("مساء dmc") ||
                normTit.contains("يحدث في مصر") || normTit.contains("علي مسئوليتي") || normTit.contains("على مسئوليتي") ||
                normTit.contains("كلمة اخيرة") || normTit.contains("حفل") || normTit.contains("طرب") || normTit.contains("استوديو") ||
                normTit.contains("برامج") || normTit.contains("بث ليلي") ||
                normTit.contains("كره القدم") || normTit.contains("ديربي") || normTit.contains("نيوزروم") ||
                normTit.contains("newsroom") || normTit.contains("news") || normTit.contains("سبورت") || normTit.contains("توك شو")
        return isNegative && !normTit.startsWith("مسلسل") && !normTit.contains("رافت الهجان") && !normTit.contains("فيلم")
    }

    /**
     * Sort key for the live lists: the user's category order (movies, series, cartoon, other
     * by default), but titles that are obviously news/sport/talk always sort as "other",
     * even when the source mislabels them.
     */
    private fun liveSortTier(type: String?, title: String?, titleEn: String?, channelName: String?): Int {
        val settings = userSettings ?: return getContentBrowseTier(type, title, titleEn, channelName)
        if (looksLikeNonFiction(title)) return settings.getPriorityForCategory("other")
        return settings.getPriorityForCategory(type ?: "other")
    }

    fun getContentBrowseTier(type: String?, title: String?, titleEn: String?, channelName: String?): Int {
        val t = (type ?: "").lowercase().trim()
        val tit = (title ?: "").lowercase().trim()
        val ch = (channelName ?: "").lowercase().trim()
        val normTit = ArabicSearchHelper.normalizeArabic(tit)
        val normCh = ArabicSearchHelper.normalizeArabic(ch)

        // 1. Negative rules: talk shows, sports, news, religion, morning shows, etc. are ALWAYS Tier 4 (Other)
        if (looksLikeNonFiction(title)) {
            return 4 // OTHER
        }

        // 2. Channel Specialization Profile
        val isMovieChannel = normCh.contains("سينما") || normCh.contains("cinema") || normCh.contains("movies") ||
                normCh.contains("أفلام") || normCh.contains("افلام") || normCh.contains("mbc 2") || normCh.contains("mbc max") ||
                normCh.contains("mbc action") || normCh.contains("fox movies") || normCh.contains("top movies") ||
                normCh.contains("star action") || normCh.contains("دبي ون") || normCh.contains("dubai one") ||
                normCh.contains("سيما")

        val isSeriesChannel = normCh.contains("دراما") || normCh.contains("drama") || normCh.contains("حكايات") ||
                normCh.contains("زي الوان") || normCh.contains("زي ألوان") || normCh.contains("zee alwan")

        val isCartoonChannel = normCh.contains("سبيستون") || normCh.contains("spacetoon") || normCh.contains("كرتون") ||
                normCh.contains("cartoon") || normCh.contains("اطفال") || normCh.contains("أطفال") || normCh.contains("kids") ||
                normCh.contains("ماجد") || normCh.contains("majid") || normCh.contains("mbc 3") || normCh.contains("براعم") ||
                normCh.contains("cn")

        // 3. Explicit Title Indicators
        val isMovieTitle = normTit.startsWith("فيلم") || normTit.contains(" فيلم ") || normTit.contains("movie") || normTit.contains("film")
        val isSeriesTitle = normTit.startsWith("مسلسل") || normTit.contains(" مسلسل ") || normTit.contains("series") ||
                normTit.contains("ج1") || normTit.contains("ج2") || normTit.contains("ج3") || normTit.contains("ج4") ||
                normTit.contains("ج5") || normTit.contains("ج6") || normTit.contains("ج7") || normTit.contains("ج8") ||
                normTit.contains("ج9") || normTit.contains("ج10") || normTit.contains("الجزء") || normTit.contains("حلقة")
        val isCartoonTitle = normTit.startsWith("كارتون") || normTit.contains("كارتون") || normTit.contains("كرتون") ||
                normTit.contains("رسوم متحركة") || normTit.contains("انمي") || normTit.contains("أنيمي") || normTit.contains("animation")

        // 1. MOVIES (Arabic & Foreign)
        if (isMovieTitle || isMovieChannel || t == "movie" || t.contains("movie") || t == "film") {
            return 1
        }

        // 2. SERIES (Arabic & Foreign)
        if (isSeriesTitle || isSeriesChannel || t == "series" || t.contains("series") || t == "drama") {
            return 2
        }

        // 3. CARTOONS
        if (isCartoonTitle || isCartoonChannel || t == "cartoon" || t == "kids" || t.contains("animation")) {
            return 3
        }

        // 4. Classifier Fallback
        val classified = ContentClassifier.classify(
            title = title ?: "",
            titleEn = titleEn,
            sourceProgramType = type,
            channelName = channelName
        )
        return CanonicalContentType.getPriority(classified.contentType)
    }

    fun parseDateTimeToMillis(dateStr: String, timeStr: String, allowNextDay: Boolean = false): Long {
        return try {
            val dParts = dateStr.split("-").map { it.toInt() }
            val tParts = timeStr.split(":").map { it.toInt() }
            if (dParts.size == 3 && tParts.size >= 2) {
                val cal = Calendar.getInstance(TimezoneHelper.BASE_TZ)
                cal.set(dParts[0], dParts[1] - 1, dParts[2], tParts[0], tParts[1], 0)
                cal.set(Calendar.MILLISECOND, 0)
                if (allowNextDay) {
                    cal.add(Calendar.DAY_OF_MONTH, 1)
                }
                cal.timeInMillis
            } else 0L
        } catch (e: Exception) {
            0L
        }
    }

    private fun ensureDataLoaded() {
        if (isLoaded || context == null) return
        try {
            var channelsLoaded: List<Channel>? = null
            val internalChannelsFile = File(context.filesDir, "channels.json")
            if (internalChannelsFile.exists() && internalChannelsFile.length() > 0) {
                try {
                    val text = internalChannelsFile.readText(Charsets.UTF_8)
                    channelsLoaded = json.decodeFromString<List<Channel>>(text)
                } catch (e: Exception) {
                    internalChannelsFile.delete()
                }
            }

            if (channelsLoaded.isNullOrEmpty()) {
                try {
                    val text = context.assets.open("channels.json").bufferedReader().use { it.readText() }
                    channelsLoaded = json.decodeFromString<List<Channel>>(text)
                } catch (e: Exception) {
                    android.util.Log.e("TvGuideRepository", "Failed loading channels from assets: ${e.message}", e)
                }
            }

            cachedChannels = (channelsLoaded ?: emptyList())
                .filter { !isIgnoredChannel(it.id, it.displayName) && !isIgnoredChannel(it.id, it.nameEn) && !isIgnoredChannel(it.id, it.nameAr) }
            channelMap = cachedChannels.associateBy { it.id }
            PosterResolver.setKnownLogos(cachedChannels.mapNotNull { it.logoUrl })
            paidChannelIds = cachedChannels.filter { it.isPaidChannel }.map { it.id }.toSet()

            indexedChannels = cachedChannels.map { ch ->
                IndexedChannel(
                    id = ch.id,
                    nameNorm = ArabicSearchHelper.normalizeArabic(ch.displayName),
                    nameEnNorm = ArabicSearchHelper.normalizeArabic(ch.nameEn),
                    categoryNorm = ArabicSearchHelper.normalizeArabic(ch.category),
                    isPaid = ch.isPaidChannel,
                    channel = ch
                )
            }

            isLoaded = true
        } catch (e: Exception) {
            android.util.Log.e("TvGuideRepository", "ensureDataLoaded failed: ${e.message}", e)
        }
    }

    suspend fun getAllRawChannels(): List<Channel> = withContext(Dispatchers.IO) {
        ensureDataLoaded()
        cachedChannels
    }

    suspend fun getChannels(category: String? = null, includePaid: Boolean = false): Result<List<Channel>> = withContext(Dispatchers.IO) {
        ensureDataLoaded()
        var filtered = cachedChannels

        val hiddenIds = userSettings?.getHiddenChannels() ?: emptySet()
        if (hiddenIds.isNotEmpty()) {
            filtered = filtered.filter { !hiddenIds.contains(it.id) }
        }

        if (!includePaid) {
            filtered = filtered.filter { !it.isPaidChannel && !paidChannelIds.contains(it.id) }
        }
        if (!category.isNullOrBlank() && category != "all") {
            val catLower = category.lowercase().trim()
            filtered = filtered.filter { (it.category ?: "").lowercase().trim() == catLower }
        }
        val db = database
        val activeChannelIds = if (db != null) {
            try {
                val set = mutableSetOf<Long>()
                db.readableDatabase.rawQuery("SELECT DISTINCT channel_id FROM schedules", null).use { cur ->
                    while (cur.moveToNext()) set.add(cur.getLong(0))
                }
                set
            } catch (e: Exception) {
                emptySet()
            }
        } else emptySet()

        val favIds = userSettings?.getFavoriteChannels() ?: emptyList()
        if (favIds.isNotEmpty()) {
            val favIndexMap = favIds.withIndex().associate { it.value to it.index }
            filtered = filtered.sortedWith(
                compareBy<Channel> { favIndexMap[it.id] ?: Int.MAX_VALUE }
                    .thenByDescending { activeChannelIds.contains(it.id) }
            )
        } else if (activeChannelIds.isNotEmpty()) {
            filtered = filtered.sortedByDescending { activeChannelIds.contains(it.id) }
        }
        Result.success(filtered)
    }

    suspend fun getChannelById(id: Long): Channel? = withContext(Dispatchers.IO) {
        ensureDataLoaded()
        channelMap[id]
    }

    suspend fun getNowAiring(includePaid: Boolean = false, timezoneOffset: Int = 0): Result<List<NowAiringItem>> = withContext(Dispatchers.IO) {
        ensureDataLoaded()
        val db = database ?: return@withContext Result.success(emptyList())

        try {
            val cal = Calendar.getInstance(TimezoneHelper.BASE_TZ)
            val nowMillis = cal.timeInMillis
            val sdfDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimezoneHelper.BASE_TZ }
            val todayDateStr = sdfDate.format(cal.time)
            val sdfTime = SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = TimezoneHelper.BASE_TZ }
            val nowTimeStr = sdfTime.format(cal.time)

            cal.add(Calendar.DAY_OF_MONTH, -1)
            val yesterdayDateStr = sdfDate.format(cal.time)

            val rawRows = db.getLiveNowSchedules(todayDateStr, yesterdayDateStr, nowTimeStr)
            val groupedByChannel = rawRows.groupBy { it.channelId }
            val items = mutableListOf<NowAiringItem>()

            for ((chId, chRows) in groupedByChannel) {
                val ch = channelMap[chId] ?: continue
                if (isIgnoredChannel(chId, ch.displayName) || isIgnoredChannel(chId, ch.nameEn) || isIgnoredChannel(chId, ch.nameAr)) continue
                if (userSettings?.isChannelHidden(chId) == true) continue
                if (!includePaid && (paidChannelIds.contains(chId) || ch.isPaidChannel)) continue

                val current = chRows.firstOrNull() ?: continue
                if (isEsportsChannelName(current.title)) continue
                if (isGenericOrUnnamedShow(current.title)) continue

                val title = current.title.trim()
                val st = current.startTime
                val et = current.endTime ?: "13:00"
                val logo = ch?.logoUrl
                val poster = current.poster.let(PosterResolver::usable) ?: logo
                val overview = current.overview
                val rating = realRating(current.rating)
                val channelName = ch?.displayName ?: "قناة"

                val sMillis = parseDateTimeToMillis(current.date, st)
                val eMillis = parseDateTimeToMillis(current.date, et, allowNextDay = et < st)
                val totalDurationMin = ((eMillis - sMillis) / (60 * 1000)).toInt().coerceAtLeast(1)
                val elapsedMin = ((nowMillis - sMillis) / (60 * 1000)).toInt().coerceIn(0, totalDurationMin)
                val progress = ((elapsedMin * 100) / totalDurationMin).coerceIn(5, 95)
                val remaining = ((eMillis - nowMillis) / (60 * 1000)).toInt().coerceAtLeast(1)

                val targetContentId = if (current.showId > 0L) current.showId else (current.programId ?: title).hashCode().toLong()

                items.add(
                    NowAiringItem(
                        broadcastId = chId * 1000L + items.size,
                        channelId = chId,
                        channelName = channelName,
                        channelLogo = logo,
                        contentId = targetContentId,
                        title = title,
                        titleEn = current.titleEn,
                        contentType = current.programType,
                        rating = rating,
                        posterPath = poster,
                        backdropPath = poster,
                        overview = overview,
                        startTime = TimezoneHelper.adjustTime(st, timezoneOffset),
                        endTime = TimezoneHelper.adjustTime(et, timezoneOffset),
                        startDatetime = "${current.date}T$st:00",
                        endDatetime = "${current.date}T$et:00",
                        remainingMinutes = remaining,
                        progressPercent = progress
                    )
                )
            }

            items.sortWith(
                compareBy<NowAiringItem> {
                    liveSortTier(it.contentType, it.title, it.titleEn, it.channelName)
                }.thenBy { it.startDatetime }
            )

            Result.success(items)
        } catch (e: Exception) {
            android.util.Log.e("TvGuideRepository", "getNowAiring error: ${e.message}", e)
            Result.success(emptyList())
        }
    }

    suspend fun getNextAiring(includePaid: Boolean = false, timezoneOffset: Int = 0): Result<List<NextAiringItem>> = withContext(Dispatchers.IO) {
        ensureDataLoaded()
        val db = database ?: return@withContext Result.success(emptyList())

        try {
            val cal = Calendar.getInstance(TimezoneHelper.BASE_TZ)
            val sdfDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimezoneHelper.BASE_TZ }
            val todayDateStr = sdfDate.format(cal.time)
            val sdfTime = SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = TimezoneHelper.BASE_TZ }
            val nowTimeStr = sdfTime.format(cal.time)

            cal.add(Calendar.DAY_OF_MONTH, 1)
            val tomorrowDateStr = sdfDate.format(cal.time)

            val rawRows = db.getUpNextSchedules(todayDateStr, tomorrowDateStr, nowTimeStr)
            val groupedByChannel = rawRows.groupBy { it.channelId }
            val items = mutableListOf<NextAiringItem>()

            for ((chId, chRows) in groupedByChannel) {
                val ch = channelMap[chId] ?: continue
                if (isIgnoredChannel(chId, ch.displayName) || isIgnoredChannel(chId, ch.nameEn) || isIgnoredChannel(chId, ch.nameAr)) continue
                if (userSettings?.isChannelHidden(chId) == true) continue
                if (!includePaid && (paidChannelIds.contains(chId) || ch.isPaidChannel)) continue

                val nextShow = chRows.firstOrNull() ?: continue
                if (isEsportsChannelName(nextShow.title)) continue
                if (isGenericOrUnnamedShow(nextShow.title)) continue

                val title = nextShow.title.trim()
                val st = nextShow.startTime
                val et = nextShow.endTime
                val logo = ch?.logoUrl
                val poster = nextShow.poster.let(PosterResolver::usable) ?: logo
                val overview = nextShow.overview
                val rating = realRating(nextShow.rating)
                val channelName = ch?.displayName ?: "قناة"
                val targetContentId = if (nextShow.showId > 0L) nextShow.showId else (nextShow.programId ?: title).hashCode().toLong()

                items.add(
                    NextAiringItem(
                        broadcastId = chId * 1000L + items.size,
                        channelId = chId,
                        channelName = channelName,
                        channelLogo = logo,
                        contentId = targetContentId,
                        title = title,
                        titleEn = nextShow.titleEn,
                        contentType = nextShow.programType,
                        rating = rating,
                        posterPath = poster,
                        backdropPath = poster,
                        overview = overview,
                        startTime = TimezoneHelper.adjustTime(st, timezoneOffset),
                        endTime = et?.let { TimezoneHelper.adjustTime(it, timezoneOffset) },
                        startDatetime = "${nextShow.date}T$st:00",
                        endDatetime = et?.let { "${nextShow.date}T$it:00" }
                    )
                )
            }

            items.sortWith(
                compareBy<NextAiringItem> {
                    liveSortTier(it.contentType, it.title, it.titleEn, it.channelName)
                }.thenBy { it.startDatetime }
            )

            Result.success(items)
        } catch (e: Exception) {
            android.util.Log.e("TvGuideRepository", "getNextAiring error: ${e.message}", e)
            Result.success(emptyList())
        }
    }

    /** Channels whose airings must not be offered: hidden ones, and paid ones unless enabled. */
    private fun excludedChannels(includePaid: Boolean): Set<Long> =
        (userSettings?.getHiddenChannels() ?: emptySet()) + (if (includePaid) emptySet() else paidChannelIds)

    suspend fun getMovies(category: String? = null, search: String? = null, includePaid: Boolean = false, timezoneOffset: Int = 0): Result<List<Content>> = withContext(Dispatchers.IO) {
        ensureDataLoaded()
        val db = database ?: return@withContext Result.success(emptyList())

        try {
            val hiddenIds = userSettings?.getHiddenChannels() ?: emptySet()
            val showSummaries = db.getShows(category, search, includePaid, limit = 150, excludedChannelIds = excludedChannels(includePaid))
            val filteredSummaries = showSummaries.filter { s ->
                (hiddenIds.isEmpty() || !hiddenIds.contains(s.nearestChannelId)) &&
                !isGenericOrUnnamedShow(s.title)
            }

            val contentList = filteredSummaries.map { s ->
                val ch = channelMap[s.nearestChannelId]
                val chName = ch?.displayName ?: (if (!s.nearestChannelName.isNullOrBlank() && s.nearestChannelName != "قناة") s.nearestChannelName else null) ?: "قناة"
                val resolvedPoster = s.poster.let(PosterResolver::usable) ?: ch?.logoUrl
                val airings = if (!s.nearestDate.isNullOrBlank() && !s.nearestTime.isNullOrBlank()) {
                    listOf(
                        Airing(
                            broadcastId = s.nearestChannelId * 1000L,
                            channelId = s.nearestChannelId,
                            contentId = s.id,
                            title = s.title,
                            channelName = chName,
                            channelLogo = ch?.logoUrl,
                            poster = resolvedPoster,
                            date = TimezoneHelper.shiftDate(s.nearestDate, s.nearestTime, timezoneOffset),
                            startTime = TimezoneHelper.adjustTime(s.nearestTime, timezoneOffset),
                            startDatetime = "${s.nearestDate}T${s.nearestTime}:00",
                            endTime = null
                        )
                    )
                } else emptyList()

                Content(
                    id = s.id,
                    titleAr = s.title,
                    titleEn = s.titleEn,
                    originalTitle = s.titleEn,
                    contentType = s.programType,
                    rating = realRating(s.rating),
                    posterPath = resolvedPoster,
                    backdropPath = resolvedPoster,
                    overview = s.overview,
                    overviewAr = s.overview,
                    genres = listOf(s.programType),
                    cast = emptyList(),
                    airingsCount = s.airingsCount,
                    airings = airings
                )
            }.sortedWith(
                compareBy<Content> { userSettings?.getPriorityForCategory(it.contentType) ?: 4 }
                    .thenByDescending { it.airingsCount }
            )

            Result.success(contentList)
        } catch (e: Exception) {
            android.util.Log.e("TvGuideRepository", "getMovies error: ${e.message}", e)
            Result.success(emptyList())
        }
    }

    fun getContentDetailsSync(id: Long, timezoneOffset: Int = 0): Content? {
        ensureDataLoaded()
        val db = database ?: return null
        return try {
            val show = db.getShowByIdOrProgramId(showId = id, programId = null, title = null) ?: return null
            val rawAirings = db.getShowAirings(show.programId, show.title)

            val airings = rawAirings.mapIndexed { idx, a ->
                val ch = channelMap[a.channelId]
                Airing(
                    broadcastId = a.channelId * 1000L + idx,
                    channelId = a.channelId,
                    contentId = show.id,
                    title = a.title,
                    channelName = ch?.displayName ?: "قناة",
                    channelLogo = ch?.logoUrl,
                    poster = PosterResolver.usable(a.poster, a.title) ?: PosterResolver.usable(show.poster, show.title) ?: ch?.logoUrl,
                    date = TimezoneHelper.shiftDate(a.date, a.startTime, timezoneOffset),
                    startTime = TimezoneHelper.adjustTime(a.startTime, timezoneOffset),
                    endTime = a.endTime?.let { TimezoneHelper.adjustTime(it, timezoneOffset) },
                    startDatetime = "${a.date}T${a.startTime}:00",
                    endDatetime = a.endTime?.let { "${a.date}T$it:00" }
                )
            }

            Content(
                id = show.id,
                titleAr = show.title,
                titleEn = show.titleEn,
                originalTitle = show.titleEn,
                contentType = show.programType,
                rating = realRating(show.rating),
                posterPath = PosterResolver.usable(show.poster, show.title),
                backdropPath = PosterResolver.usable(show.poster, show.title),
                overview = show.overview,
                overviewAr = show.overview,
                genres = listOf(show.programType),
                cast = emptyList(),
                airingsCount = airings.size,
                airings = airings
            )
        } catch (e: Exception) {
            android.util.Log.e("TvGuideRepository", "getContentDetailsSync error: ${e.message}", e)
            null
        }
    }

    fun updateShowCategory(showId: Long?, title: String?, newCategory: String): Boolean {
        val db = database ?: return false
        return db.updateShowCategory(showId, title, newCategory)
    }

    fun hideShow(title: String): Boolean {
        val db = database ?: return false
        return db.hideShow(title)
    }

    suspend fun getContentDetails(id: Long, timezoneOffset: Int = 0): Result<Content> = withContext(Dispatchers.IO) {
        val found = getContentDetailsSync(id, timezoneOffset)
        if (found != null) Result.success(found)
        else Result.failure(Exception("Content not found"))
    }

    fun getChannelScheduleSync(channelId: Long, timezoneOffset: Int = 0): List<Airing> {
        ensureDataLoaded()
        val db = database ?: return emptyList()
        return try {
            val rawAirings = db.getChannelFullSchedule(channelId)
            val ch = channelMap[channelId]

            rawAirings.mapIndexed { idx, a ->
                Airing(
                    broadcastId = channelId * 1000L + idx,
                    channelId = channelId,
                    contentId = if (a.showId > 0L) a.showId else (a.programId ?: a.title).hashCode().toLong(),
                    title = a.title,
                    channelName = ch?.displayName ?: "قناة",
                    channelLogo = ch?.logoUrl,
                    poster = a.poster.let(PosterResolver::usable) ?: ch?.logoUrl,
                    date = TimezoneHelper.shiftDate(a.date, a.startTime, timezoneOffset),
                    startTime = TimezoneHelper.adjustTime(a.startTime, timezoneOffset),
                    endTime = a.endTime?.let { TimezoneHelper.adjustTime(it, timezoneOffset) },
                    startDatetime = "${a.date}T${a.startTime}:00",
                    endDatetime = a.endTime?.let { "${a.date}T$it:00" }
                )
            }
        } catch (e: Exception) {
            android.util.Log.e("TvGuideRepository", "getChannelScheduleSync error: ${e.message}", e)
            emptyList()
        }
    }

    suspend fun getChannelSchedule(channelId: Long, date: String? = null, timezoneOffset: Int = 0): Result<List<Airing>> = withContext(Dispatchers.IO) {
        Result.success(getChannelScheduleSync(channelId, timezoneOffset))
    }

    suspend fun searchAll(query: String, includePaid: Boolean = false, timezoneOffset: Int = 0): Result<SearchResults> = withContext(Dispatchers.IO) {
        ensureDataLoaded()
        if (query.isBlank()) return@withContext Result.success(SearchResults())

        try {
            val qNorm = ArabicSearchHelper.normalizeArabic(query)

            var chSource = indexedChannels
            if (!includePaid) {
                chSource = chSource.filter { !it.isPaid }
            }
            val matchedChannels = chSource
                .filter { it.nameNorm.contains(qNorm) || it.nameEnNorm.contains(qNorm) || it.categoryNorm.contains(qNorm) }
                .map { it.channel }

            val db = database
            val matchedShows = if (db != null) {
                db.getShows(category = null, search = query, includePaid = includePaid, limit = 60, excludedChannelIds = excludedChannels(includePaid)).map { s ->
                    val airings = if (!s.nearestDate.isNullOrBlank() && !s.nearestTime.isNullOrBlank()) {
                        listOf(
                            Airing(
                                broadcastId = s.nearestChannelId * 1000L,
                                channelId = s.nearestChannelId,
                                contentId = s.id,
                                title = s.title,
                                channelName = channelMap[s.nearestChannelId]?.displayName ?: s.nearestChannelName ?: "قناة",
                                date = TimezoneHelper.shiftDate(s.nearestDate, s.nearestTime, timezoneOffset),
                                startTime = TimezoneHelper.adjustTime(s.nearestTime, timezoneOffset),
                                startDatetime = "${s.nearestDate}T${s.nearestTime}:00",
                                endTime = null
                            )
                        )
                    } else emptyList()

                    Content(
                        id = s.id,
                        titleAr = s.title,
                        titleEn = s.titleEn,
                        originalTitle = s.titleEn,
                        contentType = s.programType,
                        rating = realRating(s.rating),
                        posterPath = PosterResolver.usable(s.poster, s.title),
                        backdropPath = PosterResolver.usable(s.poster, s.title),
                        overview = s.overview,
                        overviewAr = s.overview,
                        genres = listOf(s.programType),
                        cast = emptyList(),
                        airingsCount = s.airingsCount,
                        airings = airings
                    )
                }
            } else emptyList()

            Result.success(SearchResults(channels = matchedChannels, shows = matchedShows))
        } catch (e: Exception) {
            android.util.Log.e("TvGuideRepository", "searchAll error: ${e.message}", e)
            Result.success(SearchResults())
        }
    }

    suspend fun search(query: String, includePaid: Boolean = false, timezoneOffset: Int = 0): Result<List<Content>> = withContext(Dispatchers.IO) {
        getMovies(search = query, includePaid = includePaid, timezoneOffset = timezoneOffset)
    }

    /**
     * Downloads the published channel catalog and stores it in filesDir, where
     * [ensureDataLoaded] prefers it over the bundled asset. New channels then show up
     * without an app update. A broken or suspiciously small catalog is ignored.
     */
    private fun refreshChannelCatalog(client: okhttp3.OkHttpClient) {
        val ctx = context ?: return
        try {
            val req = okhttp3.Request.Builder().url("$RELEASES_BASE/channels.json").build()
            val text = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return
                resp.body?.string()
            } ?: return
            val parsed = json.decodeFromString<List<Channel>>(text)
            if (parsed.size < 50) {
                android.util.Log.w("TvGuideSync", "Ignoring channel catalog with only ${parsed.size} channels")
                return
            }
            val target = File(ctx.filesDir, "channels.json")
            val tmp = File(ctx.filesDir, "channels.json.tmp")
            tmp.writeText(text, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.delete()
                tmp.renameTo(target)
            }
            isLoaded = false
            ensureDataLoaded()
        } catch (e: Throwable) {
            android.util.Log.w("TvGuideSync", "Channel catalog refresh failed: ${e.message}")
        }
    }

    fun hasSchedulesForToday(): Boolean {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimezoneHelper.BASE_TZ }.format(java.util.Date())
        return (database?.getSchedulesCountForDate(today) ?: 0) > 0
    }

    suspend fun syncLatestSchedulesOnline(force: Boolean = false): SyncResult = withContext(Dispatchers.IO) {
        // The UI and the background worker may both ask for a sync; run one at a time.
        val result = syncMutex.withLock { syncLocked(force) }
        if (result == SyncResult.UPDATED) _dataVersion.value = _dataVersion.value + 1
        result
    }

    // Bumped after every sync that changed the local DB, whoever ran it (UI or worker).
    private val _dataVersion = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val dataVersion: kotlinx.coroutines.flow.StateFlow<Long> = _dataVersion

    private fun syncLocked(force: Boolean): SyncResult {
        val db = database ?: return SyncResult.FAILED
        ensureDataLoaded()
        try {
            val client = httpClient

            val metaReq = okhttp3.Request.Builder().url("$RELEASES_BASE/metadata.json").build()
            val metaStr = client.newCall(metaReq).execute().use { metaResponse ->
                if (!metaResponse.isSuccessful) return SyncResult.FAILED
                metaResponse.body?.string()
            } ?: return SyncResult.FAILED
            val remoteMeta = json.decodeFromString<RemoteMetadata>(metaStr)

            val localVersion = db.getLocalVersion()
            val remoteVersion = remoteMeta.version

            // Check if local database is expired or has empty schedules for today
            val cairoTz = java.util.TimeZone.getTimeZone("Africa/Cairo")
            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply { timeZone = cairoTz }
            val todayStr = sdf.format(java.util.Date())
            val maxDate = db.getMaxScheduleDate()
            val todayCount = db.getSchedulesCountForDate(todayStr)
            val isExpiredOrEmpty = maxDate == null || maxDate < todayStr || todayCount < 30

            // `force` (manual refresh) re-checks the server now; it never re-downloads data
            // that is already current.
            val shouldSync = isExpiredOrEmpty || (remoteVersion > localVersion)
            if (!shouldSync && localVersion > 0) {
                android.util.Log.i("TvGuideSync", "Local version $localVersion is up-to-date with remote $remoteVersion. No sync needed.")
                return SyncResult.UP_TO_DATE
            }

            android.util.Log.i("TvGuideSync", "Initiating sync: localVer=$localVersion, remoteVer=$remoteVersion, isExpired=$isExpiredOrEmpty, force=$force")

            // Pick up new or changed channels before applying schedules that reference them.
            refreshChannelCatalog(client)

            // 1. Try Incremental Delta if applicable and not expired
            val deltaInfo = remoteMeta.delta
            if (!isExpiredOrEmpty && deltaInfo != null && deltaInfo.availableFrom == localVersion && deltaInfo.url.isNotBlank()) {
                try {
                    android.util.Log.i("TvGuideSync", "Attempting delta update from ${deltaInfo.url}...")
                    val deltaReq = okhttp3.Request.Builder().url(deltaInfo.url).build()
                    client.newCall(deltaReq).execute().use { dResp ->
                        if (dResp.isSuccessful) {
                            val dStr = dResp.body?.string()
                            if (!dStr.isNullOrBlank()) {
                                val deltaPayload = json.decodeFromString<DeltaPayload>(dStr)
                                val applied = db.applyDelta(deltaPayload, channelMap)
                                if (applied) {
                                    android.util.Log.i("TvGuideSync", "Delta update applied successfully to version ${deltaPayload.version}!")
                                    return SyncResult.UPDATED
                                }
                            }
                        }
                    }
                } catch (e: Throwable) {
                    android.util.Log.w("TvGuideSync", "Delta update failed: ${e.message}. Proceeding to full sync fallback.")
                }
            }

            // 2. Full Sync Fallback: Download full schedules snapshot
            android.util.Log.i("TvGuideSync", "Fetching full schedules snapshot from $liveUpdateUrl...")
            try {
                val fullReq = okhttp3.Request.Builder().url(liveUpdateUrl).build()
                client.newCall(fullReq).execute().use { fullResp ->
                    if (fullResp.isSuccessful) {
                        val fullStr = fullResp.body?.string()
                        if (!fullStr.isNullOrBlank()) {
                            val fullSchedules = json.decodeFromString<List<RawScheduleItem>>(fullStr)
                            if (fullSchedules.isNotEmpty()) {
                                // Fetch programs catalog for rich TMDB posters and descriptions
                                val programsUrl = "$RELEASES_BASE/programs.json"
                                val programsMap = try {
                                    val progReq = okhttp3.Request.Builder().url(programsUrl).build()
                                    client.newCall(progReq).execute().use { pResp ->
                                        if (pResp.isSuccessful) {
                                            val pStr = pResp.body?.string()
                                            if (!pStr.isNullOrBlank()) {
                                                json.decodeFromString<Map<String, RawProgramItem>>(pStr)
                                            } else null
                                        } else null
                                    }
                                } catch (e: Throwable) {
                                    android.util.Log.w("TvGuideSync", "Could not fetch programs.json: ${e.message}")
                                    null
                                }

                                db.applyFullSnapshot(
                                    schedules = fullSchedules,
                                    programs = programsMap,
                                    version = remoteVersion,
                                    channelsMap = channelMap
                                )
                                android.util.Log.i("TvGuideSync", "Successfully applied full schedule snapshot with ${fullSchedules.size} items (version $remoteVersion) and ${programsMap?.size ?: 0} programs!")
                                return SyncResult.UPDATED
                            }
                        }
                    } else {
                        android.util.Log.w("TvGuideSync", "Full sync HTTP error: code ${fullResp.code}")
                    }
                }
            } catch (e: Throwable) {
                android.util.Log.e("TvGuideSync", "Full schedule sync failed: ${e.message}", e)
            }
        } catch (e: Throwable) {
            android.util.Log.w("TvGuideSync", "Sync completed with error: ${e.message}")
        }
        return SyncResult.FAILED
    }
}
