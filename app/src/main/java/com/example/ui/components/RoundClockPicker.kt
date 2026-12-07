package com.example.ui.components

import android.graphics.Paint
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.util.TimeUtils
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class ClockPickerMode {
    HOUR,
    MINUTE
}

@Composable
fun RoundClockPickerDialog(
    initialTime: String,
    title: String = "Set Timing",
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
    var selectedMinute by remember { mutableIntStateOf(initMin) }
    var isPm by remember { mutableStateOf(isInitPm) }
    var pickerMode by remember { mutableStateOf(ClockPickerMode.HOUR) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.AccessTime,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("round_clock_dialog_content"),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Digital Time Header (Interactive toggle between Hour & Minute)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Hour Box
                    val hourBgColor by animateColorAsState(
                        targetValue = if (pickerMode == ClockPickerMode.HOUR)
                            MaterialTheme.colorScheme.primaryContainer
                        else
                            MaterialTheme.colorScheme.surfaceVariant,
                        label = "hour_bg"
                    )
                    val hourTextColor by animateColorAsState(
                        targetValue = if (pickerMode == ClockPickerMode.HOUR)
                            MaterialTheme.colorScheme.onPrimaryContainer
                        else
                            MaterialTheme.colorScheme.onSurfaceVariant,
                        label = "hour_text"
                    )

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = hourBgColor,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { pickerMode = ClockPickerMode.HOUR }
                            .testTag("round_clock_hour_display")
                    ) {
                        Text(
                            text = String.format(Locale.US, "%02d", selectedHour),
                            style = MaterialTheme.typography.displaySmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = hourTextColor
                            ),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }

                    Text(
                        text = ":",
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )

                    // Minute Box
                    val minBgColor by animateColorAsState(
                        targetValue = if (pickerMode == ClockPickerMode.MINUTE)
                            MaterialTheme.colorScheme.primaryContainer
                        else
                            MaterialTheme.colorScheme.surfaceVariant,
                        label = "min_bg"
                    )
                    val minTextColor by animateColorAsState(
                        targetValue = if (pickerMode == ClockPickerMode.MINUTE)
                            MaterialTheme.colorScheme.onPrimaryContainer
                        else
                            MaterialTheme.colorScheme.onSurfaceVariant,
                        label = "min_text"
                    )

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = minBgColor,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { pickerMode = ClockPickerMode.MINUTE }
                            .testTag("round_clock_minute_display")
                    ) {
                        Text(
                            text = String.format(Locale.US, "%02d", selectedMinute),
                            style = MaterialTheme.typography.displaySmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = minTextColor
                            ),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    // AM / PM Segmented Controls
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(
                            selected = !isPm,
                            onClick = { isPm = false },
                            label = { Text("AM", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .height(32.dp)
                                .testTag("round_clock_chip_am")
                        )
                        FilterChip(
                            selected = isPm,
                            onClick = { isPm = true },
                            label = { Text("PM", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .height(32.dp)
                                .testTag("round_clock_chip_pm")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Mode Indicator Label
                Text(
                    text = if (pickerMode == ClockPickerMode.HOUR) "Select Hour (1 - 12)" else "Select Minute (00 - 59, drag or tap anywhere)",
                    style = MaterialTheme.typography.labelMedium.copy(
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Circular Analog Clock Face
                RoundClockDial(
                    mode = pickerMode,
                    selectedHour = selectedHour,
                    selectedMinute = selectedMinute,
                    onHourChanged = { h ->
                        selectedHour = h
                        // Automatically advance to Minute mode for smooth workflow
                        pickerMode = ClockPickerMode.MINUTE
                    },
                    onMinuteChanged = { m ->
                        selectedMinute = m
                    },
                    modifier = Modifier
                        .size(230.dp)
                        .testTag("round_clock_face")
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Fine-tuning steppers for all minutes (0..59)
                if (pickerMode == ClockPickerMode.MINUTE) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { selectedMinute = (selectedMinute - 5 + 60) % 60 }
                                .testTag("minute_minus_5_button")
                        ) {
                            Text(
                                text = "-5m",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { selectedMinute = (selectedMinute - 1 + 60) % 60 }
                                .testTag("minute_minus_1_button")
                        ) {
                            Text(
                                text = "-1m",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        ) {
                            Text(
                                text = String.format(Locale.US, ":%02d min", selectedMinute),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { selectedMinute = (selectedMinute + 1) % 60 }
                                .testTag("minute_plus_1_button")
                        ) {
                            Text(
                                text = "+1m",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { selectedMinute = (selectedMinute + 5) % 60 }
                                .testTag("minute_plus_5_button")
                        ) {
                            Text(
                                text = "+5m",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                }

                // Quick Action Presets
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    QuickChip(label = ":00") {
                        selectedMinute = 0
                        pickerMode = ClockPickerMode.MINUTE
                    }
                    QuickChip(label = ":15") {
                        selectedMinute = 15
                        pickerMode = ClockPickerMode.MINUTE
                    }
                    QuickChip(label = ":30") {
                        selectedMinute = 30
                        pickerMode = ClockPickerMode.MINUTE
                    }
                    QuickChip(label = ":45") {
                        selectedMinute = 45
                        pickerMode = ClockPickerMode.MINUTE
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
                },
                modifier = Modifier.testTag("round_clock_confirm_button")
            ) {
                Text("Set Time")
            }
        },
        dismissButton = {
            Row {
                if (onClear != null) {
                    OutlinedButton(
                        onClick = onClear,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("round_clock_clear_button")
                    ) {
                        Text("Clear")
                    }
                }
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("round_clock_cancel_button")
                ) {
                    Text("Cancel")
                }
            }
        }
    )
}

@Composable
private fun QuickChip(
    label: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

/**
 * Custom Round Clock Dial rendering hours (1..12) or minutes (00..55)
 * with hands, indicator bubbles, and touch drag/tap interactions.
 */
@Composable
fun RoundClockDial(
    mode: ClockPickerMode,
    selectedHour: Int,
    selectedMinute: Int,
    onHourChanged: (Int) -> Unit,
    onMinuteChanged: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val dialBackgroundColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    val handColor = MaterialTheme.colorScheme.primary
    val bubbleColor = MaterialTheme.colorScheme.primary
    val onBubbleColor = MaterialTheme.colorScheme.onPrimary.toArgb()
    val numbersColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val ticksColor = MaterialTheme.colorScheme.outlineVariant.toArgb()

    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(dialBackgroundColor)
            .border(2.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), CircleShape)
            .pointerInput(mode) {
                detectTapGestures { offset ->
                    handleClockTouch(
                        touch = offset,
                        sizeWidth = size.width.toFloat(),
                        sizeHeight = size.height.toFloat(),
                        mode = mode,
                        onHourChanged = onHourChanged,
                        onMinuteChanged = onMinuteChanged
                    )
                }
            }
            .pointerInput(mode) {
                detectDragGestures { change, _ ->
                    change.consume()
                    handleClockTouch(
                        touch = change.position,
                        sizeWidth = size.width.toFloat(),
                        sizeHeight = size.height.toFloat(),
                        mode = mode,
                        onHourChanged = onHourChanged,
                        onMinuteChanged = onMinuteChanged
                    )
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val dialRadius = size.minDimension / 2f
            val numbersRadius = dialRadius * 0.74f

            // 1. Draw outer tick marks for all 60 minutes
            for (i in 0 until 60) {
                val tickAngle = (i * 6.0 - 90.0) * (PI / 180.0)
                val isMajor = i % 5 == 0
                val isCurrentMinute = (mode == ClockPickerMode.MINUTE && i == selectedMinute)

                val tickPaint = Paint().apply {
                    color = if (isCurrentMinute) handColor.toArgb() else ticksColor
                    isAntiAlias = true
                    strokeWidth = if (isCurrentMinute) 4f else (if (isMajor) 2.5f else 1.2f)
                }

                val tickOuter = dialRadius - 6f
                val tickInner = when {
                    isCurrentMinute -> dialRadius - 18f
                    isMajor -> dialRadius - 15f
                    else -> dialRadius - 10f
                }

                val startX = (center.x + tickInner * cos(tickAngle)).toFloat()
                val startY = (center.y + tickInner * sin(tickAngle)).toFloat()
                val endX = (center.x + tickOuter * cos(tickAngle)).toFloat()
                val endY = (center.y + tickOuter * sin(tickAngle)).toFloat()
                drawContext.canvas.nativeCanvas.drawLine(startX, startY, endX, endY, tickPaint)
            }

            // 2. Compute current angle of clock hand
            val targetAngleDeg = if (mode == ClockPickerMode.HOUR) {
                val h = if (selectedHour == 12) 0 else selectedHour
                (h * 30.0 - 90.0)
            } else {
                (selectedMinute * 6.0 - 90.0)
            }
            val targetAngleRad = targetAngleDeg * (PI / 180.0)

            val handTip = Offset(
                x = (center.x + numbersRadius * cos(targetAngleRad)).toFloat(),
                y = (center.y + numbersRadius * sin(targetAngleRad)).toFloat()
            )

            // 3. Draw clock hand line
            drawLine(
                color = handColor,
                start = center,
                end = handTip,
                strokeWidth = 3.dp.toPx()
            )

            // 4. Draw center pivot circle
            drawCircle(
                color = handColor,
                radius = 6.dp.toPx(),
                center = center
            )

            // 5. Draw selector bubble at hand tip
            drawCircle(
                color = bubbleColor,
                radius = 18.dp.toPx(),
                center = handTip
            )

            // 6. Draw clock numbers around circle
            val textPaint = Paint().apply {
                isAntiAlias = true
                textAlign = Paint.Align.CENTER
                textSize = 14.sp.toPx()
                typeface = android.graphics.Typeface.DEFAULT_BOLD
            }

            if (mode == ClockPickerMode.HOUR) {
                for (h in 1..12) {
                    val angleDeg = (h * 30.0 - 90.0)
                    val angleRad = angleDeg * (PI / 180.0)
                    val x = (center.x + numbersRadius * cos(angleRad)).toFloat()
                    val y = (center.y + numbersRadius * sin(angleRad)).toFloat()

                    val isSelected = h == selectedHour
                    textPaint.color = if (isSelected) onBubbleColor else numbersColor

                    // Vertically center text
                    val textY = y - ((textPaint.descent() + textPaint.ascent()) / 2f)
                    drawContext.canvas.nativeCanvas.drawText("$h", x, textY, textPaint)
                }
            } else {
                // Minute mode (00, 05, 10, ..., 55 displayed around dial)
                val isExactMultipleOf5 = selectedMinute % 5 == 0

                for (i in 0 until 12) {
                    val m = i * 5
                    val angleDeg = (m * 6.0 - 90.0)
                    val angleRad = angleDeg * (PI / 180.0)
                    val x = (center.x + numbersRadius * cos(angleRad)).toFloat()
                    val y = (center.y + numbersRadius * sin(angleRad)).toFloat()

                    val isSelected = isExactMultipleOf5 && (selectedMinute == m)
                    textPaint.color = if (isSelected) onBubbleColor else numbersColor

                    val label = String.format(Locale.US, "%02d", m)
                    val textY = y - ((textPaint.descent() + textPaint.ascent()) / 2f)
                    drawContext.canvas.nativeCanvas.drawText(label, x, textY, textPaint)
                }

                // If the selected minute is NOT an exact multiple of 5 (e.g. 07, 13, 28, 44),
                // render the exact minute number directly inside the floating selector bubble!
                if (!isExactMultipleOf5) {
                    val bubbleTextPaint = Paint().apply {
                        isAntiAlias = true
                        textAlign = Paint.Align.CENTER
                        textSize = 12.sp.toPx()
                        typeface = android.graphics.Typeface.DEFAULT_BOLD
                        color = onBubbleColor
                    }
                    val label = String.format(Locale.US, "%02d", selectedMinute)
                    val textY = handTip.y - ((bubbleTextPaint.descent() + bubbleTextPaint.ascent()) / 2f)
                    drawContext.canvas.nativeCanvas.drawText(label, handTip.x, textY, bubbleTextPaint)
                }
            }
        }
    }
}

private fun handleClockTouch(
    touch: Offset,
    sizeWidth: Float,
    sizeHeight: Float,
    mode: ClockPickerMode,
    onHourChanged: (Int) -> Unit,
    onMinuteChanged: (Int) -> Unit
) {
    val cx = sizeWidth / 2f
    val cy = sizeHeight / 2f
    val dx = touch.x - cx
    val dy = touch.y - cy

    // Angle in degrees where 12 o'clock is 0 degrees
    var angleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f
    if (angleDeg < 0f) angleDeg += 360f

    if (mode == ClockPickerMode.HOUR) {
        // 360 / 12 = 30 degrees per hour
        var hour = (angleDeg / 30f).roundToInt() % 12
        if (hour == 0) hour = 12
        onHourChanged(hour)
    } else {
        // 360 / 60 = 6 degrees per minute. All 60 minutes supported (0..59)
        val rawMinute = (angleDeg / 6f).roundToInt() % 60
        val exactMinute = if (rawMinute < 0) rawMinute + 60 else rawMinute
        onMinuteChanged(exactMinute)
    }
}
