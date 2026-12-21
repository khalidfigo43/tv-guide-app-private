package com.tvguide.app.util

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.tvguide.app.MainActivity
import com.tvguide.app.data.models.Airing
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra("EXTRA_TITLE") ?: "برنامج تلفزيوني"
        val channelName = intent.getStringExtra("EXTRA_CHANNEL") ?: "قناة فضائية"
        val startTime = intent.getStringExtra("EXTRA_TIME") ?: ""
        val notifMessage = intent.getStringExtra("EXTRA_MSG") ?: "حان موعد عرض: $title على قناة $channelName"
        val requestCode = intent.getIntExtra("EXTRA_CODE", title.hashCode())

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "tv_guide_reminders"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "تنبيهات مواعيد البرامج والأفلام",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "إشعارات تذكيرية قبل بدء البرامج والأفلام المفضلة"
                enableVibration(true)
            }
            notificationManager.createNotificationChannel(channel)
        }

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            requestCode,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("🎬 دليل التلفزيون: $title")
            .setContentText(notifMessage)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("$notifMessage\nالموعد: الساعة $startTime على قناة $channelName. نتمنى لك مشاهدة ممتعة!")
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(requestCode, notification)
    }
}

data class ReminderTimingOptions(
    val remind1HourBefore: Boolean = true,
    val remind10MinBefore: Boolean = true,
    val remindAtShowTime: Boolean = true
)

/**
 * Reminders are keyed by a stable identity (channelId + raw start datetime), not by
 * broadcastId, because broadcastId is list-index based and shifts after every sync.
 * Each reminder is persisted so it can be re-armed after reboot / app update.
 */
object ReminderManager {
    private const val PREFS_NAME = "tv_guide_reminders_prefs"
    private const val KEY_PREFIX = "remv2_"

    /** Schedule data is stored in Cairo local time (see TimezoneHelper). */
    private val BASE_TZ: TimeZone get() = TimezoneHelper.BASE_TZ

    private val OFFSETS = listOf(
        1 to 60 * 60 * 1000L,
        2 to 10 * 60 * 1000L,
        3 to 0L
    )

    fun keyFor(airing: Airing): String = "${airing.channelId}_${airing.startDatetime}"

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else true
    }

    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return am.canScheduleExactAlarms()
    }

    fun isReminderSet(context: Context, airing: Airing): Boolean =
        prefs(context).contains(KEY_PREFIX + keyFor(airing))

    /** Parses "yyyy-MM-ddTHH:mm:ss" in base time into epoch millis. */
    internal fun parseBaseDatetime(startDatetime: String): Long? = try {
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
            timeZone = BASE_TZ
            isLenient = false
        }.parse(startDatetime)?.time
    } catch (_: Exception) {
        null
    }

    /** Stable, collision-resistant PendingIntent request code per (reminder, offset). */
    internal fun requestCode(key: String, offsetType: Int): Int = (key.hashCode() * 31) + offsetType

    fun cancelReminder(context: Context, airing: Airing, title: String) {
        cancelByKey(context, keyFor(airing))
        Toast.makeText(context, "تم إلغاء التذكير لـ $title", Toast.LENGTH_SHORT).show()
    }

    private fun cancelByKey(context: Context, key: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        OFFSETS.forEach { (type, _) ->
            val pi = PendingIntent.getBroadcast(
                context, requestCode(key, type), Intent(context, ReminderReceiver::class.java),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                alarmManager.cancel(pi)
                pi.cancel()
            }
        }
        prefs(context).edit().remove(KEY_PREFIX + key).apply()
    }

    fun setReminder(
        context: Context,
        airing: Airing,
        title: String,
        channelName: String,
        options: ReminderTimingOptions = ReminderTimingOptions()
    ): Boolean {
        val showTimeMillis = parseBaseDatetime(airing.startDatetime)
        if (showTimeMillis == null || showTimeMillis <= System.currentTimeMillis()) {
            Toast.makeText(context, "لا يمكن ضبط تذكير لعرض بدأ بالفعل", Toast.LENGTH_SHORT).show()
            return false
        }
        val record = JSONObject().apply {
            put("at", showTimeMillis)
            put("title", title)
            put("channel", channelName)
            put("time", airing.startTime)
            put("h1", options.remind1HourBefore)
            put("m10", options.remind10MinBefore)
            put("now", options.remindAtShowTime)
        }
        val key = keyFor(airing)
        prefs(context).edit().putString(KEY_PREFIX + key, record.toString()).apply()
        val exact = arm(context, key, record)

        val msg = if (exact) "🔔 تم ضبط تذكير \"$title\" بنجاح!"
        else "🔔 تم ضبط تذكير \"$title\" (قد يتأخر قليلاً: فعّل \"المنبهات والتذكيرات\" للتطبيق من الإعدادات)"
        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        return true
    }

    /** Re-arms all stored future reminders and drops expired ones. Called on boot / app update. */
    fun rescheduleAll(context: Context) {
        val p = prefs(context)
        val now = System.currentTimeMillis()
        p.all.forEach { (k, v) ->
            if (!k.startsWith(KEY_PREFIX) || v !is String) return@forEach
            try {
                val record = JSONObject(v)
                if (record.getLong("at") <= now) p.edit().remove(k).apply()
                else arm(context, k.removePrefix(KEY_PREFIX), record)
            } catch (_: Exception) {
                p.edit().remove(k).apply()
            }
        }
    }

    /** @return true when exact alarms were used. */
    private fun arm(context: Context, key: String, record: JSONObject): Boolean {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val showAt = record.getLong("at")
        val title = record.optString("title")
        val channel = record.optString("channel")
        val time = record.optString("time")
        val now = System.currentTimeMillis()
        val exact = canScheduleExact(context)

        OFFSETS.forEach { (type, before) ->
            val enabled = when (type) {
                1 -> record.optBoolean("h1", true)
                2 -> record.optBoolean("m10", true)
                else -> record.optBoolean("now", true)
            }
            val at = showAt - before
            if (!enabled || at <= now) return@forEach
            val code = requestCode(key, type)
            val message = when (type) {
                1 -> "⏰ تذكير: يبدأ بعد ساعة عرض \"$title\" على قناة $channel"
                2 -> "⏳ اقترب الموعد: يبدأ بعد 10 دقائق عرض \"$title\" على قناة $channel"
                else -> "🎬 يبدأ الآن عرض \"$title\" على قناة $channel"
            }
            val intent = Intent(context, ReminderReceiver::class.java).apply {
                putExtra("EXTRA_TITLE", title)
                putExtra("EXTRA_CHANNEL", channel)
                putExtra("EXTRA_TIME", time)
                putExtra("EXTRA_MSG", message)
                putExtra("EXTRA_CODE", code)
            }
            val pi = PendingIntent.getBroadcast(
                context, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            try {
                if (exact) {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                } else {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                }
            } catch (e: SecurityException) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        }
        return exact
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                ReminderManager.rescheduleAll(context)
                ScheduleSyncWorker.enqueue(context)
            }
        }
    }
}
