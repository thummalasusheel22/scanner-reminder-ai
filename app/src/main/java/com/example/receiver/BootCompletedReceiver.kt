package com.example.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.data.AppDatabase
import com.example.notification.AlarmScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        Log.d("BootReceiver", "Received action: $action, rescheduling reminders...")

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = AppDatabase.getDatabase(context)
                val enabledReminders = db.reminderDao().getEnabledReminders()
                Log.d("BootReceiver", "Rescheduling ${enabledReminders.size} enabled reminders")
                AlarmScheduler.rescheduleAll(context, enabledReminders)
            } catch (e: Exception) {
                Log.e("BootReceiver", "Error rescheduling on boot: ${e.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }
}
