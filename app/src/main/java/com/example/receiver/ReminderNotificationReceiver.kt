package com.example.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.data.AppDatabase
import com.example.data.AppSettings
import com.example.notification.AlarmScheduler
import com.example.notification.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderNotificationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appSettings = AppSettings(context)
        if (!appSettings.notificationsEnabled) {
            Log.d("ReminderReceiver", "Notifications are master-disabled, ignoring alarm broadcast.")
            return
        }

        val reminderId = intent.getLongExtra("EXTRA_REMINDER_ID", -1L)
        val title = intent.getStringExtra("EXTRA_TITLE") ?: "Scheduled Class"
        val startTime = intent.getStringExtra("EXTRA_START_TIME") ?: "Scheduled Time"
        val minutesBefore = intent.getIntExtra("EXTRA_MINUTES_BEFORE", 10)
        val dayOfWeek = intent.getStringExtra("EXTRA_DAY_OF_WEEK") ?: "Today"
        val recurrence = intent.getStringExtra("EXTRA_RECURRENCE") ?: "Weekly"

        Log.d("ReminderReceiver", "Alarm fired for reminder #$reminderId: '$title' ($startTime)")

        // Display the notification once for the scheduled event
        NotificationHelper.showReminderNotification(
            context = context,
            reminderId = if (reminderId > 0) reminderId else System.currentTimeMillis(),
            title = title,
            time12 = startTime,
            minutesBefore = minutesBefore,
            dayOfWeek = dayOfWeek
        )

        // Reschedule for next week / day if recurring
        if (recurrence != "Once" && reminderId > 0) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val db = AppDatabase.getDatabase(context)
                    val reminder = db.reminderDao().getReminderById(reminderId)
                    if (reminder != null && reminder.isEnabled) {
                        AlarmScheduler.scheduleReminder(context, reminder)
                    }
                } catch (e: Exception) {
                    Log.e("ReminderReceiver", "Error rescheduling repeating alarm: ${e.message}")
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
