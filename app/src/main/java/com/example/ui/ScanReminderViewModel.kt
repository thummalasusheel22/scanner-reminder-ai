package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ScanReminderApp
import com.example.api.AiChatService
import com.example.api.GeminiScheduleExtractor
import com.example.data.AppSettings
import com.example.data.ThemeMode
import com.example.model.ChatMessage
import com.example.model.ReminderItem
import com.example.notification.NotificationHelper
import com.example.util.TimeUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AppScreen {
    HOME,
    SCAN,
    REVIEW_CONFIRM,
    REMINDERS_LIST,
    AI_CHAT,
    SETTINGS
}

sealed class ScanUiState {
    object Idle : ScanUiState()
    object Processing : ScanUiState()
    data class Success(val itemsCount: Int, val jsonOutput: String = "") : ScanUiState()
    data class AmbiguousScan(val itemsCount: Int, val ambiguousCount: Int, val jsonOutput: String = "") : ScanUiState()
    data class Error(val message: String, val isApiKeyMissing: Boolean = false) : ScanUiState()
}

class ScanReminderViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as ScanReminderApp
    private val repository = app.repository
    private val appSettings = AppSettings(application)

    val currentScreen = MutableStateFlow(AppScreen.HOME)

    val themeMode = MutableStateFlow(appSettings.themeMode)

    val isOnline: StateFlow<Boolean> = com.example.util.NetworkUtils.observeNetworkConnectivity(application)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.example.util.NetworkUtils.hasAnyConnectivity(application))

    val allReminders: StateFlow<List<ReminderItem>> = repository.allReminders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val todayReminders: StateFlow<List<ReminderItem>> = repository.getTodayReminders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Next upcoming reminder computed from all active reminders
    val nextUpcomingReminder: StateFlow<ReminderItem?> = allReminders.combine(todayReminders) { all, today ->
        val enabledItems = all.filter { it.isEnabled }
        if (enabledItems.isEmpty()) null
        else {
            val now = System.currentTimeMillis()
            enabledItems.minByOrNull { item ->
                val trigger = item.getNextTriggerMillis()
                if (trigger >= now) trigger else trigger + (7L * 24 * 60 * 60 * 1000)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val scanState = MutableStateFlow<ScanUiState>(ScanUiState.Idle)
    val selectedImageBitmap = MutableStateFlow<Bitmap?>(null)
    val scannedDrafts = MutableStateFlow<List<ReminderItem>>(emptyList())
    val extractedJsonString = MutableStateFlow<String>("")

    val defaultReminderMinutes = MutableStateFlow(appSettings.defaultReminderMinutesBefore)
    val notificationsEnabled = MutableStateFlow(appSettings.notificationsEnabled)

    val searchQuery = MutableStateFlow("")
    val selectedDayFilter = MutableStateFlow<String?>(null)

    val editingReminder = MutableStateFlow<ReminderItem?>(null)
    val isCreatingNew = MutableStateFlow(false)

    val snackbarMessage = MutableStateFlow<String?>(null)

    // AI Chat State
    val chatMessages = MutableStateFlow<List<ChatMessage>>(
        listOf(
            ChatMessage(
                text = "Hello! 👋 I'm your ScanReminder AI Assistant. I can help analyze your timetable, answer questions about upcoming classes, provide study tips, or format schedules. How can I assist you today?",
                isUser = false
            )
        )
    )
    val isSendingChatMessage = MutableStateFlow(false)

    fun setThemeMode(mode: ThemeMode) {
        themeMode.value = mode
        appSettings.themeMode = mode
        val label = when (mode) {
            ThemeMode.LIGHT -> "Bright / Light mode"
            ThemeMode.DARK -> "Dark mode"
            ThemeMode.SYSTEM -> "System default theme"
        }
        snackbarMessage.value = "Switched to $label"
    }

    fun toggleTheme() {
        val nextMode = when (themeMode.value) {
            ThemeMode.DARK -> ThemeMode.LIGHT
            ThemeMode.LIGHT -> ThemeMode.DARK
            ThemeMode.SYSTEM -> ThemeMode.DARK
        }
        setThemeMode(nextMode)
    }

    fun sendChatMessage(userText: String) {
        if (userText.isBlank()) return

        chatMessages.value = chatMessages.value + ChatMessage(text = userText.trim(), isUser = true)
        isSendingChatMessage.value = true

        viewModelScope.launch {
            val currentReminders = allReminders.value
            val result = AiChatService.sendMessage(
                userMessage = userText.trim(),
                conversationHistory = chatMessages.value,
                timetableItems = currentReminders
            )

            isSendingChatMessage.value = false
            result.onSuccess { reply ->
                chatMessages.value = chatMessages.value + ChatMessage(text = reply, isUser = false)
            }.onFailure { error ->
                chatMessages.value = chatMessages.value + ChatMessage(
                    text = "Sorry, I encountered an issue: ${error.localizedMessage ?: "Unknown error"}. Please check your connection or try asking again.",
                    isUser = false,
                    isError = true
                )
            }
        }
    }

    fun clearChat() {
        chatMessages.value = listOf(
            ChatMessage(
                text = "Chat history cleared. How can I help you today?",
                isUser = false
            )
        )
    }

    fun navigateTo(screen: AppScreen) {
        currentScreen.value = screen
    }

    fun clearSnackbar() {
        snackbarMessage.value = null
    }

    fun setSelectedImage(bitmap: Bitmap?) {
        selectedImageBitmap.value = bitmap
        scanState.value = ScanUiState.Idle
    }

    fun performScan(bitmap: Bitmap? = selectedImageBitmap.value) {
        if (bitmap == null) {
            scanState.value = ScanUiState.Error("Please select or capture a timetable photo first.")
            return
        }

        selectedImageBitmap.value = bitmap
        scanState.value = ScanUiState.Processing

        viewModelScope.launch {
            val result = GeminiScheduleExtractor.extractScheduleFromImage(
                bitmap = bitmap,
                defaultMinutesBefore = defaultReminderMinutes.value,
                context = getApplication()
            )
            when (result) {
                is GeminiScheduleExtractor.ExtractionResult.Success -> {
                    scannedDrafts.value = result.items
                    extractedJsonString.value = result.jsonObjectString
                    val ambiguousItems = result.items.filter { it.isAmbiguous || it.extractionConfidence < 0.7f }
                    if (ambiguousItems.isNotEmpty()) {
                        scanState.value = ScanUiState.AmbiguousScan(
                            itemsCount = result.items.size,
                            ambiguousCount = ambiguousItems.size,
                            jsonOutput = result.jsonObjectString
                        )
                    } else {
                        scanState.value = ScanUiState.Success(result.items.size, result.jsonObjectString)
                    }
                    navigateTo(AppScreen.REVIEW_CONFIRM)
                }
                is GeminiScheduleExtractor.ExtractionResult.Error -> {
                    scanState.value = ScanUiState.Error(result.message, result.isApiKeyMissing)
                }
            }
        }
    }

    fun updateDraftItem(index: Int, updatedItem: ReminderItem) {
        val current = scannedDrafts.value.toMutableList()
        if (index in current.indices) {
            current[index] = updatedItem
            scannedDrafts.value = current
            extractedJsonString.value = GeminiScheduleExtractor.formatItemsToJson(current)
        }
    }

    fun deleteDraftItem(index: Int) {
        val current = scannedDrafts.value.toMutableList()
        if (index in current.indices) {
            current.removeAt(index)
            scannedDrafts.value = current
            extractedJsonString.value = GeminiScheduleExtractor.formatItemsToJson(current)
        }
    }

    fun addDraftItem(item: ReminderItem) {
        val updated = scannedDrafts.value + item
        scannedDrafts.value = updated
        extractedJsonString.value = GeminiScheduleExtractor.formatItemsToJson(updated)
    }

    fun applyGlobalOffsetToDrafts(minutesBefore: Int) {
        scannedDrafts.value = scannedDrafts.value.map { it.copy(reminderMinutesBefore = minutesBefore) }
    }

    fun applyToEntireWeek() {
        val current = scannedDrafts.value
        if (current.isEmpty()) return
        val allDays = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
        val expanded = mutableListOf<ReminderItem>()
        // If items are currently for a single day or daily, duplicate them across all 7 days
        for (day in allDays) {
            for (item in current) {
                expanded.add(item.copy(id = 0L, dayOfWeek = day, recurrence = "Weekly"))
            }
        }
        scannedDrafts.value = expanded
        extractedJsonString.value = GeminiScheduleExtractor.formatItemsToJson(expanded)
        snackbarMessage.value = "Schedule applied to Entire Week (Mon–Sun)!"
    }

    fun applyToTodayOnly() {
        val current = scannedDrafts.value
        if (current.isEmpty()) return
        val today = TimeUtils.getTodayDayName()
        val updated = current.map { it.copy(dayOfWeek = today, recurrence = "Once") }
        scannedDrafts.value = updated
        extractedJsonString.value = GeminiScheduleExtractor.formatItemsToJson(updated)
        snackbarMessage.value = "Schedule set for Today ($today) only!"
    }

    fun aiSmartArrangeAndCheck() {
        val current = scannedDrafts.value
        if (current.isEmpty()) return
        val sorted = current.distinctBy { Pair(it.dayOfWeek.lowercase(), it.startTime.lowercase()) }
            .sortedWith(compareBy({ it.dayOfWeek }, {
                val (h, m) = TimeUtils.parse12HourTimeTo24(it.startTime)
                h * 60 + m
            }))
        scannedDrafts.value = sorted
        extractedJsonString.value = GeminiScheduleExtractor.formatItemsToJson(sorted)
        snackbarMessage.value = "AI arranged and checked schedule timings successfully!"
    }

    fun clearAllDrafts() {
        scannedDrafts.value = emptyList()
        extractedJsonString.value = ""
        selectedImageBitmap.value = null
        scanState.value = ScanUiState.Idle
        navigateTo(AppScreen.HOME)
        snackbarMessage.value = "Cleared all scanned drafts."
    }

    fun saveDraftSchedule() {
        viewModelScope.launch {
            val drafts = scannedDrafts.value
            if (drafts.isNotEmpty()) {
                repository.saveConfirmedSchedule(drafts)
                snackbarMessage.value = "Saved ${drafts.size} classes with automated reminders scheduled!"
            }
            scannedDrafts.value = emptyList()
            selectedImageBitmap.value = null
            scanState.value = ScanUiState.Idle
            navigateTo(AppScreen.HOME)
        }
    }

    fun toggleReminder(item: ReminderItem, isEnabled: Boolean) {
        viewModelScope.launch {
            repository.toggleEnabled(item, isEnabled)
            snackbarMessage.value = if (isEnabled) "Reminder enabled for ${item.title}" else "Reminder turned off for ${item.title}"
        }
    }

    fun saveReminder(item: ReminderItem) {
        viewModelScope.launch {
            if (item.id == 0L) {
                repository.insertReminder(item)
                snackbarMessage.value = "Created reminder for ${item.title}"
            } else {
                repository.updateReminder(item)
                snackbarMessage.value = "Updated ${item.title}"
            }
            editingReminder.value = null
            isCreatingNew.value = false
        }
    }

    fun deleteReminder(item: ReminderItem) {
        viewModelScope.launch {
            repository.deleteReminder(item)
            snackbarMessage.value = "Deleted reminder: ${item.title}"
        }
    }

    fun clearAllReminders() {
        viewModelScope.launch {
            repository.clearAll()
            snackbarMessage.value = "Cleared all reminders."
        }
    }

    fun setDefaultReminderMinutes(minutes: Int) {
        defaultReminderMinutes.value = minutes
        appSettings.defaultReminderMinutesBefore = minutes
        snackbarMessage.value = "Default reminder set to $minutes minutes before."
    }

    fun setNotificationsMasterEnabled(enabled: Boolean) {
        notificationsEnabled.value = enabled
        appSettings.notificationsEnabled = enabled
        viewModelScope.launch {
            val all = allReminders.value
            if (!enabled) {
                for (item in all) {
                    com.example.notification.AlarmScheduler.cancelReminder(getApplication(), item.id)
                }
                snackbarMessage.value = "All reminder notifications disabled."
            } else {
                com.example.notification.AlarmScheduler.rescheduleAll(getApplication(), all)
                snackbarMessage.value = "Reminder notifications enabled."
            }
        }
    }

    fun triggerTestNotification() {
        NotificationHelper.showTestNotification(getApplication())
        snackbarMessage.value = "Test notification sent! Check your notification bar."
    }

    fun startEditReminder(item: ReminderItem) {
        editingReminder.value = item
        isCreatingNew.value = false
    }

    fun startCreateNewReminder() {
        val today = TimeUtils.getTodayDayName()
        editingReminder.value = ReminderItem(
            id = 0,
            title = "",
            dayOfWeek = today,
            startTime = "9:00 AM",
            endTime = "10:00 AM",
            reminderMinutesBefore = defaultReminderMinutes.value,
            category = "General"
        )
        isCreatingNew.value = true
    }

    fun dismissEditReminder() {
        editingReminder.value = null
        isCreatingNew.value = false
    }

    fun triggerInstantTestReminder() {
        NotificationHelper.showReminderNotification(
            context = getApplication(),
            reminderId = 99903L,
            title = "Reminder Test",
            time12 = "Now",
            minutesBefore = 0,
            dayOfWeek = "Today"
        )
        snackbarMessage.value = "Fired instant reminder notification!"
    }

    fun getExportedTimetableJson(): String {
        return GeminiScheduleExtractor.formatItemsToJson(allReminders.value)
    }
}
