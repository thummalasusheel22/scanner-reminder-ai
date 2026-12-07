package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.example.ui.AppScreen
import com.example.ui.ScanReminderViewModel
import com.example.ui.components.CurvedBottomNavBar
import com.example.ui.components.EditReminderDialog
import com.example.ui.screens.AiChatScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.RemindersListScreen
import com.example.ui.screens.ReviewConfirmScreen
import com.example.ui.screens.ScanScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.ScanReminderTheme

class MainActivity : ComponentActivity() {

    private val viewModel: ScanReminderViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val themeMode by viewModel.themeMode.collectAsState()

            ScanReminderTheme(themeMode = themeMode) {
                val currentScreen by viewModel.currentScreen.collectAsState()
                val todayReminders by viewModel.todayReminders.collectAsState()
                val allReminders by viewModel.allReminders.collectAsState()
                val nextReminder by viewModel.nextUpcomingReminder.collectAsState()
                val scanState by viewModel.scanState.collectAsState()
                val selectedBitmap by viewModel.selectedImageBitmap.collectAsState()
                val scannedDrafts by viewModel.scannedDrafts.collectAsState()
                val extractedJson by viewModel.extractedJsonString.collectAsState()
                val defaultOffset by viewModel.defaultReminderMinutes.collectAsState()
                val notificationsEnabled by viewModel.notificationsEnabled.collectAsState()
                val editingReminder by viewModel.editingReminder.collectAsState()
                val isCreatingNew by viewModel.isCreatingNew.collectAsState()
                val snackbarMessage by viewModel.snackbarMessage.collectAsState()
                val chatMessages by viewModel.chatMessages.collectAsState()
                val isSendingChatMessage by viewModel.isSendingChatMessage.collectAsState()
                val snackbarHostState = remember { SnackbarHostState() }

                // Request Notification Permission on Android 13+
                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { /* handle granted/denied */ }

                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        if (ContextCompat.checkSelfPermission(
                                this@MainActivity,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }

                // Show Snackbar on user notification message
                LaunchedEffect(snackbarMessage) {
                    snackbarMessage?.let { msg ->
                        snackbarHostState.showSnackbar(
                            message = msg,
                            duration = SnackbarDuration.Short
                        )
                        viewModel.clearSnackbar()
                    }
                }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (currentScreen != AppScreen.REVIEW_CONFIRM) {
                            CurvedBottomNavBar(
                                currentScreen = currentScreen,
                                onNavigate = { viewModel.navigateTo(it) }
                            )
                        }
                    }
                ) { innerPadding ->
                    AnimatedContent(
                        targetState = currentScreen,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        modifier = Modifier.padding(innerPadding),
                        label = "ScreenTransition"
                    ) { screen ->
                        when (screen) {
                            AppScreen.HOME -> {
                                HomeScreen(
                                    todayReminders = todayReminders,
                                    allReminders = allReminders,
                                    nextReminder = nextReminder,
                                    totalCount = allReminders.size,
                                    currentThemeMode = themeMode,
                                    onToggleTheme = { viewModel.toggleTheme() },
                                    onNavigate = { viewModel.navigateTo(it) },
                                    onToggleReminder = { item, enabled -> viewModel.toggleReminder(item, enabled) },
                                    onEditReminder = { item -> viewModel.startEditReminder(item) },
                                    onDeleteReminder = { item -> viewModel.deleteReminder(item) },
                                    onAddManual = { viewModel.startCreateNewReminder() },
                                    onClearAll = { viewModel.clearAllReminders() }
                                )
                            }

                            AppScreen.SCAN -> {
                                ScanScreen(
                                    selectedBitmap = selectedBitmap,
                                    scanState = scanState,
                                    onImageSelected = { viewModel.setSelectedImage(it) },
                                    onScan = { viewModel.performScan(it) },
                                    onNavigateBack = { viewModel.navigateTo(AppScreen.HOME) }
                                )
                            }

                            AppScreen.REVIEW_CONFIRM -> {
                                ReviewConfirmScreen(
                                    drafts = scannedDrafts,
                                    defaultOffset = defaultOffset,
                                    onUpdateDraft = { index, item -> viewModel.updateDraftItem(index, item) },
                                    onDeleteDraft = { index -> viewModel.deleteDraftItem(index) },
                                    onAddDraft = { item -> viewModel.addDraftItem(item) },
                                    onApplyGlobalOffset = { viewModel.applyGlobalOffsetToDrafts(it) },
                                    onSaveSchedule = { viewModel.saveDraftSchedule() },
                                    onScanAgain = { viewModel.navigateTo(AppScreen.SCAN) },
                                    onClearAllDrafts = { viewModel.clearAllDrafts() },
                                    onApplyToEntireWeek = { viewModel.applyToEntireWeek() },
                                    onApplyToTodayOnly = { viewModel.applyToTodayOnly() },
                                    onAiSmartArrange = { viewModel.aiSmartArrangeAndCheck() },
                                    rawJsonOutput = extractedJsonString
                                )
                            }

                            AppScreen.REMINDERS_LIST -> {
                                RemindersListScreen(
                                    reminders = allReminders,
                                    onToggleReminder = { item, enabled -> viewModel.toggleReminder(item, enabled) },
                                    onEditReminder = { item -> viewModel.startEditReminder(item) },
                                    onDeleteReminder = { item -> viewModel.deleteReminder(item) },
                                    onAddNew = { viewModel.startCreateNewReminder() },
                                    onScanClick = { viewModel.navigateTo(AppScreen.SCAN) },
                                    onNavigateBack = { viewModel.navigateTo(AppScreen.HOME) },
                                    onClearAll = { viewModel.clearAllReminders() }
                                )
                            }

                            AppScreen.AI_CHAT -> {
                                AiChatScreen(
                                    chatMessages = chatMessages,
                                    isSending = isSendingChatMessage,
                                    timetableItems = allReminders,
                                    onSendMessage = { query -> viewModel.sendChatMessage(query) },
                                    onClearChat = { viewModel.clearChat() },
                                    onNavigateBack = { viewModel.navigateTo(AppScreen.HOME) }
                                )
                            }

                            AppScreen.SETTINGS -> {
                                SettingsScreen(
                                    defaultOffset = defaultOffset,
                                    notificationsEnabled = notificationsEnabled,
                                    currentThemeMode = themeMode,
                                    onSetThemeMode = { viewModel.setThemeMode(it) },
                                    onSetDefaultOffset = { viewModel.setDefaultReminderMinutes(it) },
                                    onToggleNotifications = { viewModel.setNotificationsMasterEnabled(it) },
                                    onTestNotification = { viewModel.triggerInstantTestReminder() },
                                    onClearAll = { viewModel.clearAllReminders() },
                                    onNavigateToAiChat = { viewModel.navigateTo(AppScreen.AI_CHAT) },
                                    onNavigateBack = { viewModel.navigateTo(AppScreen.HOME) }
                                )
                            }
                        }
                    }

                    // Edit / Add Reminder Dialog
                    editingReminder?.let { item ->
                        EditReminderDialog(
                            item = item,
                            isNew = isCreatingNew,
                            onDismiss = { viewModel.dismissEditReminder() },
                            onSave = { savedItem -> viewModel.saveReminder(savedItem) }
                        )
                    }
                }
            }
        }
    }
}
