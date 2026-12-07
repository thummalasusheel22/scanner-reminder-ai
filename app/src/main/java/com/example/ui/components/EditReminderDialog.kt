package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ReminderItem
import com.example.util.TimeUtils
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditReminderDialog(
    item: ReminderItem,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: (ReminderItem) -> Unit
) {
    var title by remember { mutableStateOf(item.title) }
    var dayOfWeek by remember { mutableStateOf(item.dayOfWeek) }
    var startTime by remember { mutableStateOf(TimeUtils.formatTo12Hour(item.startTime)) }
    var endTime by remember { mutableStateOf(item.endTime?.let { TimeUtils.formatTo12Hour(it) } ?: "") }
    var reminderOffset by remember { mutableIntStateOf(item.reminderMinutesBefore) }
    var recurrence by remember { mutableStateOf(item.recurrence) }
    var category by remember { mutableStateOf(item.category ?: "General") }

    var showTimePickerForStart by remember { mutableStateOf(false) }
    var showTimePickerForEnd by remember { mutableStateOf(false) }

    val days = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday", "Daily")
    val offsets = listOf(
        0 to "At time",
        5 to "5m before",
        10 to "10m before",
        15 to "15m before",
        30 to "30m before"
    )
    val recurrences = listOf("Weekly", "Daily", "Once")
    val categories = listOf("Class", "Meeting", "Gym", "Study", "Work", "General")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isNew) "Add Schedule Reminder" else "Edit Reminder",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Title Field
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Activity / Subject Name") },
                    placeholder = { Text("e.g. Mathematics, Gym, Team Meeting") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reminder_title_input")
                )

                // Day Selection
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Day of Week Schedule",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        days.forEach { d ->
                            FilterChip(
                                selected = dayOfWeek.equals(d, ignoreCase = true),
                                onClick = { dayOfWeek = d },
                                label = { Text(d) },
                                modifier = Modifier.testTag("chip_day_$d")
                            )
                        }
                    }
                }

                // Time Pickers (Strictly 12-Hour AM/PM)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Start Time Box
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { showTimePickerForStart = true }
                            .testTag("start_time_selector")
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "Start Time (12-hr)",
                                style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.primary)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.AccessTime,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = startTime,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        }
                    }

                    // End Time Box (Optional)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { showTimePickerForEnd = true }
                            .testTag("end_time_selector")
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "End Time (Optional)",
                                style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.AccessTime,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.outline
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (endTime.isNotBlank()) endTime else "None",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = if (endTime.isNotBlank()) FontWeight.Bold else FontWeight.Normal,
                                        color = if (endTime.isNotBlank()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline
                                    )
                                )
                            }
                        }
                    }
                }

                // Reminder Offset Selection (Automatic notifications requirement)
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.NotificationsActive,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Remind Me",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        offsets.forEach { (mins, label) ->
                            FilterChip(
                                selected = reminderOffset == mins,
                                onClick = { reminderOffset = mins },
                                label = { Text(label) },
                                modifier = Modifier.testTag("chip_offset_$mins")
                            )
                        }
                    }
                }

                // Recurrence
                Column {
                    Text(
                        text = "Repeat",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        recurrences.forEach { r ->
                            FilterChip(
                                selected = recurrence == r,
                                onClick = { recurrence = r },
                                label = { Text(r) },
                                modifier = Modifier.testTag("chip_recurrence_$r")
                            )
                        }
                    }
                }

                // Category
                Column {
                    Text(
                        text = "Category",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        categories.forEach { c ->
                            FilterChip(
                                selected = category.equals(c, ignoreCase = true),
                                onClick = { category = c },
                                label = { Text(c) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isNotBlank()) {
                        onSave(
                            item.copy(
                                title = title.trim(),
                                dayOfWeek = TimeUtils.normalizeDay(dayOfWeek),
                                startTime = TimeUtils.formatTo12Hour(startTime),
                                endTime = if (endTime.isNotBlank()) TimeUtils.formatTo12Hour(endTime) else null,
                                reminderMinutesBefore = reminderOffset,
                                recurrence = recurrence,
                                category = category,
                                isEnabled = true
                            )
                        )
                    }
                },
                enabled = title.isNotBlank(),
                modifier = Modifier.testTag("save_dialog_button")
            ) {
                Text(if (isNew) "Add Reminder" else "Save Changes")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_dialog_button")
            ) {
                Text("Cancel")
            }
        }
    )

    // Round Clock Analog Time Picker Dialogs
    if (showTimePickerForStart) {
        RoundClockPickerDialog(
            initialTime = startTime,
            title = "Set Start Time",
            onDismiss = { showTimePickerForStart = false },
            onTimeSelected = { selected ->
                startTime = selected
                showTimePickerForStart = false
            }
        )
    }

    if (showTimePickerForEnd) {
        RoundClockPickerDialog(
            initialTime = if (endTime.isNotBlank()) endTime else "10:00 AM",
            title = "Set End Time",
            onDismiss = { showTimePickerForEnd = false },
            onTimeSelected = { selected ->
                endTime = selected
                showTimePickerForEnd = false
            },
            onClear = {
                endTime = ""
                showTimePickerForEnd = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimePicker12HourDialog(
    initialTime: String,
    title: String,
    onDismiss: () -> Unit,
    onTimeSelected: (String) -> Unit,
    onClear: (() -> Unit)? = null
) {
    val (initHour24, initMin) = TimeUtils.parse12HourTimeTo24(initialTime)
    val isInitPm = initHour24 >= 12
    val initHour12 = when {
        initHour24 == 0 -> 12
        initHour24 > 12 -> initHour24 - 12
        else -> initHour24
    }

    var selectedHour by remember { mutableIntStateOf(initHour12) }
    var selectedMinute by remember { mutableIntStateOf((initMin / 5) * 5) }
    var isPm by remember { mutableStateOf(isInitPm) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Formatted display preview
                val previewTime = String.format(
                    Locale.US,
                    "%d:%02d %s",
                    selectedHour,
                    selectedMinute,
                    if (isPm) "PM" else "AM"
                )

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.padding(vertical = 8.dp)
                ) {
                    Text(
                        text = previewTime,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // AM / PM Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    FilterChip(
                        selected = !isPm,
                        onClick = { isPm = false },
                        label = { Text("AM", fontWeight = FontWeight.Bold) },
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    FilterChip(
                        selected = isPm,
                        onClick = { isPm = true },
                        label = { Text("PM", fontWeight = FontWeight.Bold) },
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Hour Grid (1..12)
                Text(
                    text = "Hour",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(4.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    (1..12).forEach { h ->
                        FilterChip(
                            selected = selectedHour == h,
                            onClick = { selectedHour = h },
                            label = { Text("$h") },
                            modifier = Modifier.padding(2.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Minute Grid (00, 05, 10, ..., 55)
                Text(
                    text = "Minute",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(4.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    listOf(0, 5, 10, 15, 20, 25, 30, 35, 40, 45, 50, 55).forEach { m ->
                        FilterChip(
                            selected = selectedMinute == m,
                            onClick = { selectedMinute = m },
                            label = { Text(String.format(Locale.US, "%02d", m)) },
                            modifier = Modifier.padding(2.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val formatted = String.format(
                        Locale.US,
                        "%d:%02d %s",
                        selectedHour,
                        selectedMinute,
                        if (isPm) "PM" else "AM"
                    )
                    onTimeSelected(formatted)
                }
            ) {
                Text("Set Time")
            }
        },
        dismissButton = {
            Row {
                if (onClear != null) {
                    OutlinedButton(
                        onClick = onClear,
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Text("Clear")
                    }
                }
                OutlinedButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}
