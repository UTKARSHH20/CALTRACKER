package com.onlynaren.openmycaltracker.data

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.onlynaren.openmycaltracker.MainActivity
import com.onlynaren.openmycaltracker.R
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * One reminder a day to log what he ate.
 *
 * It was the app's biggest gap: everything else asks to be opened, and a tracker that never asks
 * loses days. The reminder is a single daily alarm, off until it is turned on, and the app only
 * ever asks for it once he turns it on.
 *
 * An inexact repeating alarm would be simpler, but Android is allowed to shift those by minutes and
 * a nudge that drifts is worse than none. This arms one alarm for the next occurrence, and the
 * receiver arms the next one after it fires, so the alarm is exact without asking for the exact-alarm
 * permission (which is for alarms that must fire to the second, not for "about eight in the evening").
 */
object Reminders {

    const val CHANNEL_ID = "daily_reminder"
    private const val REQUEST_CODE = 7311
    private const val NOTIFICATION_ID = 7311

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Daily reminder",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "A reminder to log the day, once a day"
                setShowBadge(true)
            }
        )
    }

    /**
     * The next time this reminder should fire, in epoch milliseconds.
     *
     * Pure and injectable so it can be tested without an alarm: today at the chosen minute if that
     * is still ahead, otherwise tomorrow. A timezone is passed in rather than read, so the test can
     * pin one.
     */
    fun nextTriggerMillis(
        minuteOfDay: Int,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ): Long {
        val minute = minuteOfDay.coerceIn(0, 24 * 60 - 1)
        val now = java.time.Instant.ofEpochMilli(nowMillis).atZone(zone)
        var target = now.toLocalDate().atTime(LocalTime.of(minute / 60, minute % 60)).atZone(zone)
        if (!target.toInstant().isAfter(now.toInstant())) {
            target = target.plusDays(1)
        }
        return target.toInstant().toEpochMilli()
    }

    fun schedule(context: Context, minuteOfDay: Int) {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        ensureChannel(context)
        val pending = alarmIntent(context, minuteOfDay)
        val at = nextTriggerMillis(minuteOfDay, System.currentTimeMillis())
        // setAndAllowWhileIdle keeps a doze-ing phone from holding the nudge until he picks it up.
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
    }

    fun cancel(context: Context) {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        alarm.cancel(alarmIntent(context, 0))
    }

    private fun alarmIntent(context: Context, minuteOfDay: Int): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_REMIND
            putExtra(EXTRA_MINUTE_OF_DAY, minuteOfDay)
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** The notification itself. Quiet, one line, and it opens the app on today. */
    fun showNotification(context: Context, loggedToday: Boolean) {
        ensureChannel(context)
        val open = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val content = PendingIntent.getActivity(
            context,
            0,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = if (loggedToday) {
            "You have logged today. A line for dinner and the day is closed."
        } else {
            "Nothing logged yet today. A minute now beats guessing later."
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            // The monochrome gauge: a notification icon is drawn as a single-colour silhouette,
            // so the full-colour launcher tile would lose its shape here.
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle("CALTRACKER")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(content)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }

    const val ACTION_REMIND = "com.onlynaren.openmycaltracker.REMIND"
    const val EXTRA_MINUTE_OF_DAY = "minute_of_day"
}

/** Fires at the time he chose, then arms tomorrow's. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Reminders.ACTION_REMIND) return
        val store = LocalStore(context)
        val settings = store.loadSettings()
        if (!settings.reminderEnabled) return
        val loggedToday = store.loadLogs().any { it.date == LocalDate.now().toString() }
        Reminders.showNotification(context, loggedToday)
        // The alarm is one-shot, so the next one is armed here. If the phone was off at the time,
        // this still runs late and the next one lands tomorrow at the chosen minute.
        Reminders.schedule(context, settings.reminderMinuteOfDay)
    }
}

/** A reboot clears every alarm; this puts the reminder back. */
class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_TIME_CHANGED &&
            action != Intent.ACTION_TIMEZONE_CHANGED
        ) return
        val settings = LocalStore(context).loadSettings()
        if (settings.reminderEnabled) {
            Reminders.schedule(context, settings.reminderMinuteOfDay)
        } else {
            Reminders.cancel(context)
        }
    }
}
