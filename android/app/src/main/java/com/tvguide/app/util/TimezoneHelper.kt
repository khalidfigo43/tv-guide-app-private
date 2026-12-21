package com.tvguide.app.util

import java.util.Locale
import java.util.TimeZone

data class AppCountryTimezone(
    val id: String,
    val countryNameAr: String,
    val flag: String,
    /** IANA zone used for this choice; null = follow the device time zone. */
    val zoneId: String?,
    val isAuto: Boolean = false
)

object TimezoneHelper {

    val supportedCountries = listOf(
        AppCountryTimezone(
            id = "AUTO",
            countryNameAr = "تحديد تلقائي (حسب موقع وتوقيت هاتفك)",
            flag = "📍",
            zoneId = null,
            isAuto = true
        ),
        AppCountryTimezone(
            id = "EG",
            countryNameAr = "مصر (توقيت القاهرة)",
            flag = "🇪🇬",
            zoneId = "Africa/Cairo"
        ),
        AppCountryTimezone(
            id = "SA",
            countryNameAr = "المملكة العربية السعودية (توقيت مكة)",
            flag = "🇸🇦",
            zoneId = "Asia/Riyadh"
        ),
        AppCountryTimezone(
            id = "AE",
            countryNameAr = "الإمارات العربية المتحدة (توقيت دبي)",
            flag = "🇦🇪",
            zoneId = "Asia/Dubai"
        ),
        AppCountryTimezone(
            id = "KW_QA_BH",
            countryNameAr = "الكويت، قطر، البحرين (توقيت الخليج)",
            flag = "🇰🇼 🇶🇦 🇧🇭",
            zoneId = "Asia/Riyadh"
        ),
        AppCountryTimezone(
            id = "IQ",
            countryNameAr = "العراق (توقيت بغداد)",
            flag = "🇮🇶",
            zoneId = "Asia/Baghdad"
        ),
        AppCountryTimezone(
            id = "LEVANT",
            countryNameAr = "الأردن، فلسطين، لبنان، سوريا",
            flag = "🇯🇴 🇵🇸 🇱🇧 🇸🇾",
            zoneId = "Asia/Amman"
        ),
        AppCountryTimezone(
            id = "SD_LY",
            countryNameAr = "السودان وليبيا (توقيت طرابلس والخرطوم)",
            flag = "🇸🇩 🇱🇾",
            zoneId = "Africa/Tripoli"
        ),
        AppCountryTimezone(
            id = "DZ_TN",
            countryNameAr = "الجزائر وتونس",
            flag = "🇩🇿 🇹🇳",
            zoneId = "Africa/Algiers"
        ),
        AppCountryTimezone(
            id = "MA",
            countryNameAr = "المملكة المغربية (توقيت الرباط)",
            flag = "🇲🇦",
            zoneId = "Africa/Casablanca"
        ),
        AppCountryTimezone(
            id = "GMT",
            countryNameAr = "توقيت غرينتش العالمي (UTC)",
            flag = "🌍",
            zoneId = "UTC"
        )
    )

    /** Schedule data is published in Cairo local time (DST-aware). */
    val BASE_TZ: TimeZone = TimeZone.getTimeZone("Africa/Cairo")

    /** Whole-hour difference between [zone] and Cairo at [atMillis]. */
    fun offsetFromBaseHours(zone: TimeZone, atMillis: Long = System.currentTimeMillis()): Int =
        (zone.getOffset(atMillis) - BASE_TZ.getOffset(atMillis)) / (3600 * 1000)

    fun getEffectiveOffset(selected: AppCountryTimezone): Int {
        val zone = selected.zoneId?.let { TimeZone.getTimeZone(it) } ?: TimeZone.getDefault()
        return offsetFromBaseHours(zone)
    }

    fun detectDefaultCountry(): AppCountryTimezone {
        return try {
            val countryCode = Locale.getDefault().country.uppercase()
            when (countryCode) {
                "EG" -> supportedCountries.first { it.id == "EG" }
                "SA" -> supportedCountries.first { it.id == "SA" }
                "AE" -> supportedCountries.first { it.id == "AE" }
                "KW", "QA", "BH" -> supportedCountries.first { it.id == "KW_QA_BH" }
                "IQ" -> supportedCountries.first { it.id == "IQ" }
                "JO", "PS", "LB", "SY" -> supportedCountries.first { it.id == "LEVANT" }
                "SD", "LY" -> supportedCountries.first { it.id == "SD_LY" }
                "DZ", "TN" -> supportedCountries.first { it.id == "DZ_TN" }
                "MA" -> supportedCountries.first { it.id == "MA" }
                else -> supportedCountries.first { it.id == "AUTO" }
            }
        } catch (e: Exception) {
            supportedCountries.first { it.id == "AUTO" }
        }
    }

    fun adjustTime(timeStr: String?, offsetHours: Int): String {
        if (timeStr.isNullOrBlank() || offsetHours == 0) return timeStr ?: "12:00"
        return try {
            val parts = timeStr.trim().split(":")
            if (parts.size < 2) return timeStr
            val h = parts[0].toIntOrNull() ?: 12
            val m = parts[1].toIntOrNull() ?: 0

            var adjustedH = (h + offsetHours) % 24
            if (adjustedH < 0) adjustedH += 24

            // Locale.US keeps ASCII digits on Arabic-language phones.
            String.format(Locale.US, "%02d:%02d", adjustedH, m)
        } catch (e: Exception) {
            timeStr
        }
    }

    /**
     * Date of a Cairo [date] + [timeStr] after shifting by [offsetHours]; moves to the
     * previous/next day when the shifted time crosses midnight. Returns [date] unchanged
     * when the input cannot be parsed.
     */
    fun shiftDate(date: String?, timeStr: String?, offsetHours: Int): String {
        if (date.isNullOrBlank()) return date ?: ""
        if (offsetHours == 0 || timeStr.isNullOrBlank()) return date
        return try {
            val parts = timeStr.trim().split(":")
            val minutes = (parts[0].toInt() * 60) + parts.getOrElse(1) { "0" }.toInt() + offsetHours * 60
            val dayDelta = Math.floorDiv(minutes, 24 * 60)
            if (dayDelta == 0) return date
            val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
                isLenient = false
            }
            val cal = java.util.Calendar.getInstance(TimeZone.getTimeZone("UTC"))
            cal.time = fmt.parse(date) ?: return date
            cal.add(java.util.Calendar.DAY_OF_MONTH, dayDelta)
            fmt.format(cal.time)
        } catch (e: Exception) {
            date
        }
    }

    /** Epoch millis of a Cairo "yyyy-MM-ddTHH:mm[:ss]" datetime, or null. */
    fun baseDatetimeToMillis(datetime: String?): Long? {
        if (datetime.isNullOrBlank()) return null
        val pattern = if (datetime.length > 16) "yyyy-MM-dd'T'HH:mm:ss" else "yyyy-MM-dd'T'HH:mm"
        return try {
            java.text.SimpleDateFormat(pattern, Locale.US).apply {
                timeZone = BASE_TZ
                isLenient = false
            }.parse(datetime)?.time
        } catch (e: Exception) {
            null
        }
    }
}
