package com.example.data

import android.content.Context
import com.example.model.ReminderItem
import com.example.notification.AlarmScheduler
import com.example.util.TimeUtils
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ReminderRepository(
    private val reminderDao: ReminderDao,
    private val context: Context
) {

    val allReminders: Flow<List<ReminderItem>> = reminderDao.getAllRemindersFlow()

    fun getTodayReminders(): Flow<List<ReminderItem>> {
        val todayName = TimeUtils.getTodayDayName()
        return reminderDao.getAllRemindersFlow().map { list ->
            list.filter { item ->
                item.dayOfWeek.equals(todayName, ignoreCase = true) ||
                item.dayOfWeek.equals("Daily", ignoreCase = true) ||
                item.dayOfWeek.equals("Today", ignoreCase = true)
            }.sortedBy { it.getNextTriggerMillis() }
        }
    }

    suspend fun insertReminder(item: ReminderItem): Long {
        val id = reminderDao.insertReminder(item)
        val savedItem = item.copy(id = id)
        if (savedItem.isEnabled) {
            AlarmScheduler.scheduleReminder(context, savedItem)
        }
        return id
    }

    suspend fun insertAll(items: List<ReminderItem>): List<Long> {
        val ids = reminderDao.insertAll(items)
        for (i in items.indices) {
            val savedItem = items[i].copy(id = ids[i])
            if (savedItem.isEnabled) {
                AlarmScheduler.scheduleReminder(context, savedItem)
            }
        }
        return ids
    }

    /**
     * Saves confirmed classes while strictly avoiding duplicate notifications and duplicate entries.
     * Matches against existing schedule entries on (dayOfWeek, startTime) or title to cancel old alarms,
     * preserve edits, and rebuild notification schedules cleanly.
     */
    suspend fun saveConfirmedSchedule(items: List<ReminderItem>): List<Long> {
        val existingItems = reminderDao.getEnabledReminders()
        val existingSlotMap = existingItems.associateBy {
            "${it.dayOfWeek.lowercase().trim()}_${it.startTime.lowercase().trim()}"
        }
        val existingTitleMap = existingItems.associateBy {
            "${it.dayOfWeek.lowercase().trim()}_${it.title.lowercase().trim()}"
        }

        val resultIds = mutableListOf<Long>()
        for (newItem in items) {
            val slotKey = "${newItem.dayOfWeek.lowercase().trim()}_${newItem.startTime.lowercase().trim()}"
            val titleKey = "${newItem.dayOfWeek.lowercase().trim()}_${newItem.title.lowercase().trim()}"
            val existing = existingSlotMap[slotKey] ?: existingTitleMap[titleKey]

            val itemToSave = if (existing != null) {
                // Cancel existing alarm before updating to prevent duplicate notifications
                AlarmScheduler.cancelReminder(context, existing.id)
                newItem.copy(id = existing.id)
            } else if (newItem.id > 0L) {
                AlarmScheduler.cancelReminder(context, newItem.id)
                newItem
            } else {
                newItem
            }

            val savedId = if (itemToSave.id > 0L) {
                reminderDao.updateReminder(itemToSave)
                itemToSave.id
            } else {
                reminderDao.insertReminder(itemToSave)
            }

            val finalItem = itemToSave.copy(id = savedId)
            if (finalItem.isEnabled) {
                AlarmScheduler.scheduleReminder(context, finalItem)
            }
            resultIds.add(savedId)
        }
        return resultIds
    }

    suspend fun updateReminder(item: ReminderItem) {
        reminderDao.updateReminder(item)
        if (item.isEnabled) {
            AlarmScheduler.scheduleReminder(context, item)
        } else {
            AlarmScheduler.cancelReminder(context, item.id)
        }
    }

    suspend fun toggleEnabled(item: ReminderItem, enabled: Boolean) {
        val updated = item.copy(isEnabled = enabled)
        reminderDao.updateReminder(updated)
        if (enabled) {
            AlarmScheduler.scheduleReminder(context, updated)
        } else {
            AlarmScheduler.cancelReminder(context, item.id)
        }
    }

    suspend fun deleteReminder(item: ReminderItem) {
        AlarmScheduler.cancelReminder(context, item.id)
        reminderDao.deleteReminder(item)
    }

    suspend fun deleteById(id: Long) {
        AlarmScheduler.cancelReminder(context, id)
        reminderDao.deleteById(id)
    }

    suspend fun clearAll() {
        val enabled = reminderDao.getEnabledReminders()
        for (item in enabled) {
            AlarmScheduler.cancelReminder(context, item.id)
        }
        reminderDao.clearAll()
    }
}
