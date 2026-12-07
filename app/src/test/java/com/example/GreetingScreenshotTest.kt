package com.example

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.example.model.ReminderItem
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.ScanReminderTheme
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [36])
class GreetingScreenshotTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun greeting_screenshot() {
    composeTestRule.setContent {
      ScanReminderTheme {
        HomeScreen(
          todayReminders = listOf(
            ReminderItem(
              id = 1,
              title = "Study",
              dayOfWeek = "Monday",
              startTime = "6:00 PM",
              reminderMinutesBefore = 10,
              category = "Study"
            )
          ),
          allReminders = listOf(
            ReminderItem(
              id = 1,
              title = "Study",
              dayOfWeek = "Monday",
              startTime = "6:00 PM",
              reminderMinutesBefore = 10,
              category = "Study"
            )
          ),
          nextReminder = ReminderItem(
            id = 1,
            title = "Study",
            dayOfWeek = "Monday",
            startTime = "6:00 PM",
            reminderMinutesBefore = 10,
            category = "Study"
          ),
          totalCount = 1,
          onNavigate = {},
          onToggleReminder = { _, _ -> },
          onEditReminder = {},
          onDeleteReminder = {},
          onAddManual = {}
        )
      }
    }

    composeTestRule.onRoot().captureRoboImage(filePath = "src/test/screenshots/home_screen.png")
  }
}
