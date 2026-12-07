package com.example.api

import android.graphics.Bitmap
import android.util.Log
import com.example.model.ReminderItem
import com.example.util.TimeUtils
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.regex.Pattern
import kotlin.coroutines.resume
import kotlin.math.abs

object OcrScheduleParser {
    private const val TAG = "OcrScheduleParser"
    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val dayPattern = Pattern.compile(
        "\\b(Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|Sunday|Mon|Tue|Wed|Thu|Fri|Sat|Sun)\\b",
        Pattern.CASE_INSENSITIVE
    )

    data class OcrItemBox(
        val text: String,
        val x: Int,
        val y: Int,
        val width: Int,
        val height: Int
    ) {
        val left: Int get() = x
        val right: Int get() = x + width
        val top: Int get() = y
        val bottom: Int get() = y + height
        val centerX: Float get() = x + width / 2f
        val centerY: Float get() = y + height / 2f
    }

    data class DayHeader(
        val day: String,
        val centerX: Float,
        val centerY: Float,
        val left: Int,
        val right: Int,
        val top: Int,
        val bottom: Int
    )

    private data class TimeSlot(
        val startTimeRaw: String,
        val endTimeRaw: String,
        val centerX: Float,
        val centerY: Float
    )

    private data class TimeMatch(
        val start: Int,
        val end: Int,
        val startRaw: String,
        val endRaw: String
    )

    private enum class Orientation {
        COLUMNS, // Weekday headers across the top (X-axis)
        ROWS,    // Weekday headers down the left (Y-axis)
        INLINE   // Each line or block has its own weekday
    }

    /**
     * Runs on-device ML Kit OCR on the bitmap to extract text and bounding geometry.
     */
    suspend fun recognizeText(bitmap: Bitmap): Text? = withContext(Dispatchers.Default) {
        suspendCancellableCoroutine { continuation ->
            try {
                val inputImage = InputImage.fromBitmap(bitmap, 0)
                recognizer.process(inputImage)
                    .addOnSuccessListener { visionText ->
                        if (continuation.isActive) {
                            continuation.resume(visionText)
                        }
                    }
                    .addOnFailureListener { e ->
                        Log.e(TAG, "ML Kit OCR failed: ${e.message}", e)
                        if (continuation.isActive) {
                            continuation.resume(null)
                        }
                    }
            } catch (e: Exception) {
                Log.e(TAG, "Error initializing ML Kit input: ${e.message}", e)
                if (continuation.isActive) {
                    continuation.resume(null)
                }
            }
        }
    }

    /**
     * Parses raw OCR text into structured schedule items.
     * Identifies day headings (Monday through Sunday), assigns classes to their exact day column/row,
     * extracts 12-hour AM/PM times, and never defaults missing or uncertain weekdays to Saturday.
     */
    fun parseOcrTextToSchedule(visionText: Text?, defaultMinutesBefore: Int = 10): List<ReminderItem> {
        if (visionText == null || visionText.text.isBlank()) return emptyList()

        val fullText = visionText.text
        val items = mutableListOf<ReminderItem>()

        // 1. Collect all lines and individual elements with bounding geometry
        val allLines = mutableListOf<OcrItemBox>()
        val allElements = mutableListOf<OcrItemBox>()

        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                val lineRect = line.boundingBox
                val box = OcrItemBox(
                    text = line.text.trim(),
                    x = lineRect?.left ?: 0,
                    y = lineRect?.top ?: 0,
                    width = lineRect?.width() ?: 0,
                    height = lineRect?.height() ?: 0
                )
                allLines.add(box)

                for (element in line.elements) {
                    val elemRect = element.boundingBox
                    allElements.add(
                        OcrItemBox(
                            text = element.text.trim(),
                            x = elemRect?.left ?: box.x,
                            y = elemRect?.top ?: box.y,
                            width = elemRect?.width() ?: (box.width / line.elements.size.coerceAtLeast(1)),
                            height = elemRect?.height() ?: box.height
                        )
                    )
                }
            }
        }

        if (allLines.isEmpty()) return emptyList()

        val timeRangePattern = Pattern.compile(
            "(\\b\\d{1,2}[:.]\\d{2}\\s*(?:[AaPp][Mm])?)\\s*(?:-|–|—|to)\\s*(\\b\\d{1,2}[:.]\\d{2}\\s*(?:[AaPp][Mm])?)",
            Pattern.CASE_INSENSITIVE
        )
        val singleTimePattern = Pattern.compile(
            "\\b(\\d{1,2}[:.]\\d{2})\\s*([AaPp][Mm])?\\b",
            Pattern.CASE_INSENSITIVE
        )

        // 2. Identify all detected weekday headers from elements and lines
        val dayHeadersRaw = mutableListOf<DayHeader>()

        // Check elements first (each word has its own precise X/Y coordinate)
        for (elem in allElements) {
            val dMatcher = dayPattern.matcher(elem.text)
            if (dMatcher.matches() || (dMatcher.find() && elem.text.length <= 15)) {
                val matchedDay = dMatcher.group(1) ?: elem.text
                val normalized = TimeUtils.normalizeDay(matchedDay)
                if (normalized in TimeUtils.getAllDays()) {
                    dayHeadersRaw.add(
                        DayHeader(
                            day = normalized,
                            centerX = elem.centerX,
                            centerY = elem.centerY,
                            left = elem.left,
                            right = elem.right,
                            top = elem.top,
                            bottom = elem.bottom
                        )
                    )
                }
            }
        }

        // If elements didn't yield enough headers, inspect lines
        if (dayHeadersRaw.size < 2) {
            for (line in allLines) {
                val dMatcher = dayPattern.matcher(line.text)
                while (dMatcher.find()) {
                    val matchedDay = dMatcher.group(1) ?: ""
                    val normalized = TimeUtils.normalizeDay(matchedDay)
                    if (normalized in TimeUtils.getAllDays()) {
                        val startChar = dMatcher.start()
                        val endChar = dMatcher.end()
                        val len = line.text.length.coerceAtLeast(1)
                        val fracX = (startChar + endChar) / (2f * len)
                        val approxCenterX = line.left + fracX * line.width
                        dayHeadersRaw.add(
                            DayHeader(
                                day = normalized,
                                centerX = approxCenterX,
                                centerY = line.centerY,
                                left = (line.left + (startChar.toFloat() / len) * line.width).toInt(),
                                right = (line.left + (endChar.toFloat() / len) * line.width).toInt(),
                                top = line.top,
                                bottom = line.bottom
                            )
                        )
                    }
                }
            }
        }

        // Deduplicate day headers: keep the earliest/topmost one per weekday
        val uniqueDayHeaders = dayHeadersRaw
            .groupBy { it.day }
            .mapValues { (_, headers) -> headers.minByOrNull { it.centerY } ?: headers.first() }
            .values
            .toList()

        // 3. Determine Table Orientation (Columns vs Rows vs Inline)
        val orientation: Orientation
        val sortedColHeaders: List<DayHeader>
        val sortedRowHeaders: List<DayHeader>

        if (uniqueDayHeaders.size >= 2) {
            val minX = uniqueDayHeaders.minOf { it.centerX }
            val maxX = uniqueDayHeaders.maxOf { it.centerX }
            val minY = uniqueDayHeaders.minOf { it.centerY }
            val maxY = uniqueDayHeaders.maxOf { it.centerY }
            val xSpread = maxX - minX
            val ySpread = maxY - minY

            if (xSpread > ySpread * 1.15f) {
                // Distinct columns across the X axis
                orientation = Orientation.COLUMNS
                sortedColHeaders = uniqueDayHeaders.sortedBy { it.centerX }
                sortedRowHeaders = emptyList()
            } else if (ySpread > xSpread * 1.15f) {
                // Distinct rows down the Y axis
                orientation = Orientation.ROWS
                sortedRowHeaders = uniqueDayHeaders.sortedBy { it.centerY }
                sortedColHeaders = emptyList()
            } else {
                val avgY = uniqueDayHeaders.map { it.centerY }.average()
                val yVariance = uniqueDayHeaders.map { abs(it.centerY - avgY) }.average()
                if (yVariance < 60) {
                    orientation = Orientation.COLUMNS
                    sortedColHeaders = uniqueDayHeaders.sortedBy { it.centerX }
                    sortedRowHeaders = emptyList()
                } else {
                    orientation = Orientation.ROWS
                    sortedRowHeaders = uniqueDayHeaders.sortedBy { it.centerY }
                    sortedColHeaders = emptyList()
                }
            }
        } else {
            orientation = Orientation.INLINE
            sortedColHeaders = emptyList()
            sortedRowHeaders = emptyList()
        }

        // 4. Collect explicit time slots / time headers
        val detectedTimeSlots = mutableListOf<TimeSlot>()
        for (line in allLines) {
            val rangeM = timeRangePattern.matcher(line.text)
            if (rangeM.find()) {
                val startT = rangeM.group(1) ?: ""
                val endT = rangeM.group(2) ?: ""
                detectedTimeSlots.add(
                    TimeSlot(
                        startTimeRaw = startT,
                        endTimeRaw = endT,
                        centerX = line.centerX,
                        centerY = line.centerY
                    )
                )
            }
        }

        // Set of header texts to avoid parsing day labels as subjects
        val headerTexts = uniqueDayHeaders.map { it.day.lowercase(Locale.US) }.toSet()

        // 5. Function to accurately determine weekday for a given text box or line
        fun determineWeekday(box: OcrItemBox, segmentText: String, fullLineText: String): String? {
            // First: explicit day in the segment text
            val segMatcher = dayPattern.matcher(segmentText)
            if (segMatcher.find()) {
                val dayStr = segMatcher.group(1) ?: ""
                val expanded = TimeUtils.expandDayRangeOrDays(dayStr)
                if (expanded.isNotEmpty()) return expanded.first()
            }

            // Second: explicit day at the beginning of the entire line
            val lineMatcher = dayPattern.matcher(fullLineText)
            if (lineMatcher.find()) {
                val dayStr = lineMatcher.group(1) ?: ""
                val expanded = TimeUtils.expandDayRangeOrDays(dayStr)
                if (expanded.isNotEmpty()) return expanded.first()
            }

            // Third: if table is organized by COLUMNS (X-axis)
            if (orientation == Orientation.COLUMNS && sortedColHeaders.isNotEmpty()) {
                // Find column boundaries
                val targetX = box.centerX
                if (sortedColHeaders.size == 1) {
                    return sortedColHeaders.first().day
                }

                // Partition horizontal space into column zones
                for (idx in sortedColHeaders.indices) {
                    val prevDivider = if (idx == 0) Float.NEGATIVE_INFINITY else (sortedColHeaders[idx - 1].centerX + sortedColHeaders[idx].centerX) / 2f
                    val nextDivider = if (idx == sortedColHeaders.size - 1) Float.POSITIVE_INFINITY else (sortedColHeaders[idx].centerX + sortedColHeaders[idx + 1].centerX) / 2f

                    if (targetX >= prevDivider && targetX < nextDivider) {
                        return sortedColHeaders[idx].day
                    }
                }
                return sortedColHeaders.minByOrNull { abs(targetX - it.centerX) }?.day
            }

            // Fourth: if table is organized by ROWS (Y-axis)
            if (orientation == Orientation.ROWS && sortedRowHeaders.isNotEmpty()) {
                val targetY = box.centerY
                if (sortedRowHeaders.size == 1) {
                    return sortedRowHeaders.first().day
                }

                // Partition vertical space into row zones
                for (idx in sortedRowHeaders.indices) {
                    val prevDivider = if (idx == 0) Float.NEGATIVE_INFINITY else (sortedRowHeaders[idx - 1].centerY + sortedRowHeaders[idx].centerY) / 2f
                    val nextDivider = if (idx == sortedRowHeaders.size - 1) Float.POSITIVE_INFINITY else (sortedRowHeaders[idx].centerY + sortedRowHeaders[idx + 1].centerY) / 2f

                    if (targetY >= prevDivider && targetY < nextDivider) {
                        return sortedRowHeaders[idx].day
                    }
                }
                return sortedRowHeaders.minByOrNull { abs(targetY - it.centerY) }?.day
            }

            return null
        }

        // 6. Process all lines
        for (i in allLines.indices) {
            val line = allLines[i]
            val text = line.text.trim()
            if (text.isBlank()) continue

            val cleanLower = text.lowercase(Locale.US)

            // Skip lines that are purely day header labels (e.g. "Monday", "Tuesday")
            if (headerTexts.contains(cleanLower) || (cleanLower.length <= 12 && dayPattern.matcher(cleanLower).matches())) {
                continue
            }

            // Skip lines indicating a day with no classes
            if (cleanLower.contains("no class") || cleanLower.contains("no classes") ||
                cleanLower.contains("holiday") || cleanLower.contains("off day")
            ) {
                continue
            }

            // A line might contain multiple slots separated by pipes or delimiters
            val segments = if (text.contains("|") || text.contains(";")) {
                text.split(Pattern.compile("[|;]+")).map { it.trim() }.filter { it.isNotBlank() }
            } else {
                listOf(text)
            }

            for (segment in segments) {
                val segLower = segment.lowercase(Locale.US)
                if (segLower.contains("no class") || segLower.contains("no classes") || segLower.contains("holiday")) {
                    continue
                }

                val assignedDay = determineWeekday(line, segment, text)

                val rangeMatcher = timeRangePattern.matcher(segment)
                val matches = mutableListOf<TimeMatch>()
                while (rangeMatcher.find()) {
                    matches.add(
                        TimeMatch(
                            start = rangeMatcher.start(),
                            end = rangeMatcher.end(),
                            startRaw = rangeMatcher.group(1) ?: "",
                            endRaw = rangeMatcher.group(2) ?: ""
                        )
                    )
                }

                if (matches.isNotEmpty()) {
                    for (mIdx in matches.indices) {
                        val m = matches[mIdx]
                        val nextStart = if (mIdx + 1 < matches.size) matches[mIdx + 1].start else segment.length
                        val rawTitlePart = segment.substring(m.end, nextStart)
                            .replace(dayPattern.pattern().toRegex(RegexOption.IGNORE_CASE), "")
                            .trim(' ', '-', ':', '|', '/', ',', ';')

                        val isTitleInferred = rawTitlePart.length < 2
                        val targetDay = assignedDay ?: "Unassigned"
                        val isAmbiguous = isTitleInferred || rawTitlePart.contains("?") || targetDay == "Unassigned"
                        val confidence = if (isAmbiguous) 0.5f else 0.95f

                        val finalTitle = if (!isTitleInferred) {
                            rawTitlePart
                        } else if (matches.size == 1 && i + 1 < allLines.size && !allLines[i + 1].text.contains(":") && allLines[i + 1].text.length >= 2) {
                            allLines[i + 1].text.trim()
                        } else {
                            "Class (${m.startRaw})"
                        }

                        if (isValidActivityTitle(finalTitle)) {
                            val category = detectCategory(finalTitle)
                            val splitItems = TimeUtils.splitAcrossTimeSlots(
                                title = finalTitle,
                                dayOfWeek = targetDay,
                                startTime12 = m.startRaw,
                                endTime12 = if (m.endRaw.isNotBlank()) m.endRaw else null,
                                specificDate = if (targetDay != "Unassigned") TimeUtils.getIsoDateForDayOfWeek(targetDay) else null,
                                defaultMinutesBefore = defaultMinutesBefore,
                                category = category,
                                confidence = confidence,
                                isAmbiguous = isAmbiguous
                            )
                            items.addAll(splitItems)
                        }
                    }
                } else if (isValidActivityTitle(segment)) {
                    // Title in a grid cell without inline time - match to closest time slot
                    val closestTimeSlot = if (orientation == Orientation.COLUMNS) {
                        detectedTimeSlots.minByOrNull { abs(line.centerY - it.centerY) }
                    } else {
                        detectedTimeSlots.minByOrNull { abs(line.centerX - it.centerX) }
                    }

                    if (closestTimeSlot != null && assignedDay != null) {
                        val category = detectCategory(segment)
                        val splitItems = TimeUtils.splitAcrossTimeSlots(
                            title = segment,
                            dayOfWeek = assignedDay,
                            startTime12 = closestTimeSlot.startTimeRaw,
                            endTime12 = closestTimeSlot.endTimeRaw,
                            specificDate = TimeUtils.getIsoDateForDayOfWeek(assignedDay),
                            defaultMinutesBefore = defaultMinutesBefore,
                            category = category,
                            confidence = 0.90f,
                            isAmbiguous = false
                        )
                        items.addAll(splitItems)
                    }
                }
            }
        }

        // 7. Robust fallback: Never assign all entries to Saturday
        if (items.isEmpty()) {
            val textLines = fullText.lines()
            var currentDay: String? = null

            for (cleanLine in textLines.map { it.trim() }) {
                if (cleanLine.isBlank()) continue

                val cleanLower = cleanLine.lowercase(Locale.US)
                if (cleanLower.contains("no class") || cleanLower.contains("holiday")) continue

                val dayM = dayPattern.matcher(cleanLine)
                if (dayM.find()) {
                    val d = dayM.group(1) ?: ""
                    val exp = TimeUtils.expandDayRangeOrDays(d)
                    if (exp.isNotEmpty()) {
                        currentDay = exp.first()
                    }
                }

                val singleM = singleTimePattern.matcher(cleanLine)
                if (singleM.find()) {
                    val t = singleM.group(0) ?: ""
                    val t12 = TimeUtils.formatTo12Hour(t)
                    val title = cleanLine.replace(t, "").trim(' ', '-', ':', '|')
                    if (isValidActivityTitle(title)) {
                        val targetDay = currentDay ?: "Unassigned"
                        val isAmbiguous = currentDay == null
                        items.add(
                            ReminderItem(
                                title = title,
                                dayOfWeek = targetDay,
                                startTime = t12,
                                endTime = null,
                                recurrence = "Weekly",
                                reminderMinutesBefore = defaultMinutesBefore,
                                category = detectCategory(title),
                                extractionConfidence = if (!isAmbiguous) 0.85f else 0.50f,
                                isAmbiguous = isAmbiguous
                            )
                        )
                    }
                }
            }
        }

        // Deduplicate identical items that might be read from multiple text blocks
        val uniqueItems = items.distinctBy {
            "${it.dayOfWeek.lowercase()}_${it.startTime.lowercase()}_${it.title.lowercase()}"
        }

        return uniqueItems.sortedWith(
            compareBy<ReminderItem> { TimeUtils.getDayOrder(it.dayOfWeek) }
                .thenComparing { a, b -> TimeUtils.compareTimes(a.startTime, b.startTime) }
        )
    }

    private fun isValidActivityTitle(title: String): Boolean {
        val trimmed = title.trim()
        if (trimmed.length < 2) return false
        val lower = trimmed.lowercase(Locale.US)
        if (lower in listOf(
                "time", "day", "day/time", "day/", "day / time", "time/day", "period", "periods", "slot", "slots",
                "lunch", "break", "am", "pm",
                "mon", "tue", "wed", "thu", "fri", "sat", "sun",
                "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
                "no classes", "holiday", "none", "room", "schedule", "matrix", "subject", "subjects", "hour", "hours"
            )
        ) return false
        if (lower.contains("day/time") || lower.contains("day / time") || lower.contains("time / day")) return false
        if (trimmed.matches(Regex(".*\\d{1,2}[:.]\\d{2}.*", RegexOption.IGNORE_CASE)) &&
            (lower.contains("-") || lower.contains("to") || lower.contains("–") || lower.contains("am") || lower.contains("pm"))) {
            if (!lower.contains("lab") && !lower.contains("class") && !lower.contains("session") && !lower.contains("lecture") && !lower.contains("practical")) {
                return false
            }
        }
        return true
    }

    private fun detectCategory(title: String): String {
        val lower = title.lowercase(Locale.US)
        return when {
            lower.contains("lab") || lower.contains("lecture") || lower.contains("class") ||
            lower.contains("math") || lower.contains("physics") || lower.contains("chem") ||
            lower.contains("bio") || lower.contains("eng") || lower.contains("cs") ||
            lower.contains("history") || lower.contains("data") || lower.contains("network") ||
            lower.contains("operating") || lower.contains("systems") || lower.contains("science") -> "Class"

            lower.contains("meeting") || lower.contains("standup") || lower.contains("sync") ||
            lower.contains("call") || lower.contains("seminar") || lower.contains("workshop") -> "Meeting"

            lower.contains("gym") || lower.contains("workout") || lower.contains("fitness") ||
            lower.contains("run") || lower.contains("yoga") -> "Gym"

            lower.contains("study") || lower.contains("revision") || lower.contains("exam") ||
            lower.contains("homework") || lower.contains("practice") -> "Study"

            lower.contains("shift") || lower.contains("office") || lower.contains("duty") ||
            lower.contains("work") -> "Work"

            else -> "General"
        }
    }
}
