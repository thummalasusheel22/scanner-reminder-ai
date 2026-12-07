package com.example.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.util.TimeUtils

@Entity(
    tableName = "reminders",
    indices = [
        Index(value = ["dayOfWeek"]),
        Index(value = ["startTime"])
    ]
)
data class ReminderItem(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val dayOfWeek: String, // e.g. "Monday", "Tuesday", "Daily"
    val specificDate: String? = null, // e.g. "2026-08-20" or null
    val startTime: String, // strictly 12-hour formatted e.g. "9:00 AM" or "6:00 PM"
    val endTime: String? = null, // strictly 12-hour formatted e.g. "10:30 AM"
    val recurrence: String = "Weekly", // "Weekly", "Daily", "Once"
    val reminderMinutesBefore: Int = 10, // 0, 5, 10, 15, 30
    val isEnabled: Boolean = true,
    val category: String? = null, // e.g. "Class", "Meeting", "Gym", "Study", "Work"
    val extractionConfidence: Float = 1.0f, // 0.0f to 1.0f
    val isAmbiguous: Boolean = false, // Flagged for manual correction if cell was unclear
    val createdAt: Long = System.currentTimeMillis()
) {
    /**
     * Computes the next alarm trigger epoch timestamp in milliseconds.
     */
    fun getNextTriggerMillis(): Long {
        return TimeUtils.calculateNextTriggerTimeMillis(
            dayOfWeek = dayOfWeek,
            specificDate = specificDate,
            startTime = startTime,
            reminderMinutesBefore = reminderMinutesBefore
        )
    }

    /**
     * Readable reminder message e.g., "starts in 10 minutes (6:00 PM)" or "starts now (9:00 AM)"
     */
    fun getNotificationMessage(): String {
        return if (reminderMinutesBefore == 0) {
            "$title starts now at $startTime"
        } else {
            "$title starts in $reminderMinutesBefore minutes ($startTime)"
        }
    }

    // Direct property aliases for activity title, date, and time
    val activityTitle: String get() = title
    val date: String? get() = specificDate
    val time: String get() = startTime
}
