package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.model.ReminderItem
import kotlinx.coroutines.flow.Flow

@Dao
interface ReminderDao {

    @Query("SELECT * FROM reminders ORDER BY id DESC")
    fun getAllRemindersFlow(): Flow<List<ReminderItem>>

    @Query("SELECT * FROM reminders WHERE isEnabled = 1")
    suspend fun getEnabledReminders(): List<ReminderItem>

    @Query("SELECT * FROM reminders WHERE id = :id LIMIT 1")
    suspend fun getReminderById(id: Long): ReminderItem?

    @Query("SELECT * FROM reminders WHERE dayOfWeek = :dayOfWeek OR dayOfWeek = 'Daily' ORDER BY id ASC")
    fun getRemindersByDayFlow(dayOfWeek: String): Flow<List<ReminderItem>>

    @Query("SELECT * FROM reminders WHERE dayOfWeek = :dayOfWeek ORDER BY startTime ASC")
    suspend fun getRemindersByDay(dayOfWeek: String): List<ReminderItem>

    @Query("SELECT COUNT(*) FROM reminders")
    fun getRemindersCountFlow(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReminder(reminder: ReminderItem): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(reminders: List<ReminderItem>): List<Long>

    @Update
    suspend fun updateReminder(reminder: ReminderItem)

    @Delete
    suspend fun deleteReminder(reminder: ReminderItem)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM reminders")
    suspend fun clearAll()
}
