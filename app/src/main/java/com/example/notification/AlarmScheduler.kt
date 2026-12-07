package com.example.notification

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.data.AppSettings
import com.example.model.ReminderItem
import com.example.receiver.ReminderNotificationReceiver

object AlarmScheduler {

    private const val TAG = "AlarmScheduler"

    /**
     * Schedules a single, precisely timed notification for a confirmed class reminder.
     * Guaranteed to fire strictly in the future at the intended reminder time.
     * Never schedules past reminders to fire immediately.
     */
    fun scheduleReminder(context: Context, item: ReminderItem) {
        val appSettings = AppSettings(context)
        if (!appSettings.notificationsEnabled) {
            cancelReminder(context, item.id)
            return
        }

        if (!item.isEnabled) {
            cancelReminder(context, item.id)
            return
        }

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val now = System.currentTimeMillis()
        val triggerMillis = item.getNextTriggerMillis()

        // Critical: Never schedule past reminders to fire immediately.
        if (triggerMillis <= now) {
            Log.d(TAG, "Skipping past reminder for '${item.title}': trigger ($triggerMillis) <= now ($now)")
            return
        }

        // Always cancel any existing alarm for this item before scheduling to avoid duplicates
        cancelReminder(context, item.id)

        val intent = Intent(context, ReminderNotificationReceiver::class.java).apply {
            action = "com.example.ACTION_REMINDER_NOTIFICATION"
            putExtra("EXTRA_REMINDER_ID", item.id)
            putExtra("EXTRA_TITLE", item.title)
            putExtra("EXTRA_START_TIME", item.startTime)
            putExtra("EXTRA_MINUTES_BEFORE", item.reminderMinutesBefore)
            putExtra("EXTRA_DAY_OF_WEEK", item.dayOfWeek)
            putExtra("EXTRA_RECURRENCE", item.recurrence)
        }

        val requestCode = (item.id % Int.MAX_VALUE).toInt()
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                val showIntent = Intent(context, com.example.MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra("EXTRA_REMINDER_ID", item.id)
                }
                val showPendingIntent = PendingIntent.getActivity(
                    context,
                    requestCode + 100000,
                    showIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val alarmClockInfo = AlarmManager.AlarmClockInfo(triggerMillis, showPendingIntent)
                alarmManager.setAlarmClock(alarmClockInfo, pendingIntent)
                Log.d(TAG, "Scheduled alarm for '${item.title}' at $triggerMillis (lead: ${item.reminderMinutesBefore}m)")
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerMillis,
                    pendingIntent
                )
            } else {
                alarmManager.setExact(
                    AlarmManager.RTC_WAKEUP,
                    triggerMillis,
                    pendingIntent
                )
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "Exact alarm permission restriction, using setAndAllowWhileIdle: ${e.message}")
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        triggerMillis,
                        pendingIntent
                    )
                } else {
                    alarmManager.set(
                        AlarmManager.RTC_WAKEUP,
                        triggerMillis,
                        pendingIntent
                    )
                }
            } catch (fallbackEx: Exception) {
                Log.e(TAG, "Inexact fallback failed: ${fallbackEx.message}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to schedule alarm: ${e.message}")
        }
    }

    /**
     * Cancels any scheduled alarm and background notification for the specified reminder ID.
     */
    fun cancelReminder(context: Context, reminderId: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, ReminderNotificationReceiver::class.java).apply {
            action = "com.example.ACTION_REMINDER_NOTIFICATION"
        }
        val requestCode = (reminderId % Int.MAX_VALUE).toInt()
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
            Log.d(TAG, "Successfully cancelled alarm for ID $reminderId")
        } catch (e: Exception) {
            Log.w(TAG, "Error cancelling alarm: ${e.message}")
        }
    }

    /**
     * Reschedules all active reminders cleanly without duplicate triggers.
     */
    fun rescheduleAll(context: Context, items: List<ReminderItem>) {
        val appSettings = AppSettings(context)
        if (!appSettings.notificationsEnabled) {
            for (item in items) {
                cancelReminder(context, item.id)
            }
            return
        }

        for (item in items) {
            if (item.isEnabled) {
                scheduleReminder(context, item)
            } else {
                cancelReminder(context, item.id)
            }
        }
    }
}
