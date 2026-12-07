package com.example

import android.app.Application
import com.example.data.AppDatabase
import com.example.data.ReminderRepository
import com.example.notification.NotificationHelper

class ScanReminderApp : Application() {

    val database by lazy { AppDatabase.getDatabase(this) }
    val repository by lazy { ReminderRepository(database.reminderDao(), applicationContext) }

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.createNotificationChannel(this)
    }
}
