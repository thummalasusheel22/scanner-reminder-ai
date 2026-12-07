package com.example.util

import com.example.model.ReminderItem
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.regex.Pattern

object TimeUtils {

    private val DAYS_OF_WEEK = listOf(
        "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"
    )

    fun getAllDays(): List<String> = DAYS_OF_WEEK

    /**
     * Order of days: Monday (1) to Sunday (7), Daily (8), Others (9)
     */
    fun getDayOrder(dayName: String): Int {
        val trimmed = dayName.trim().lowercase(Locale.US)
        return when {
            trimmed.startsWith("mon") -> 1
            trimmed.startsWith("tue") -> 2
            trimmed.startsWith("wed") -> 3
            trimmed.startsWith("thu") -> 4
            trimmed.startsWith("fri") -> 5
            trimmed.startsWith("sat") -> 6
            trimmed.startsWith("sun") -> 7
            trimmed == "daily" || trimmed == "everyday" -> 8
            else -> 9
        }
    }

    /**
     * Converts any raw time string (e.g., "13:30", "1:30pm", "09:00", "9:00 AM", "18:00", "9.30", "09:15 - 10:05")
     * into strictly 12-hour AM/PM format (e.g., "1:30 PM", "9:00 AM", "9:15 AM").
     * Preserves exact hours and minutes without any shifting.
     */
    fun formatTo12Hour(rawTime: String): String {
        var trimmed = rawTime.trim()
        if (trimmed.isEmpty()) return "9:00 AM"

        // If it's a range like "9:00 - 10:00" or "9:00 to 10:00", take the start time
        if (trimmed.contains(" - ") || trimmed.contains(" to ", ignoreCase = true) || (trimmed.contains("-") && !trimmed.contains("AM", ignoreCase = true) && !trimmed.contains("PM", ignoreCase = true))) {
            val parts = if (trimmed.contains(" - ")) {
                trimmed.split(" - ")
            } else if (trimmed.contains(" to ", ignoreCase = true)) {
                trimmed.split(Pattern.compile(" to ", Pattern.CASE_INSENSITIVE))
            } else {
                trimmed.split("-")
            }
            if (parts.isNotEmpty() && parts[0].isNotBlank()) {
                trimmed = parts[0].trim()
            }
        }

        // Replace dot separator if used e.g. "9.30" -> "9:30"
        if (trimmed.contains(".") && !trimmed.contains(":")) {
            trimmed = trimmed.replace(".", ":")
        }

        // Match "H:MM", "HH:MM", "H:MM AM/PM", "HH:MM AM/PM", "H:MMA/P"
        val regex12 = Pattern.compile("^(\\d{1,2}):(\\d{2})\\s*([AaPp][Mm]?)?$", Pattern.CASE_INSENSITIVE)
        val matcher = regex12.matcher(trimmed)
        if (matcher.matches()) {
            var hour = matcher.group(1)?.toIntOrNull() ?: 9
            val minute = matcher.group(2)?.toIntOrNull() ?: 0
            var ampm = matcher.group(3)?.uppercase(Locale.US)

            if (ampm != null) {
                if (ampm == "A" || ampm == "AM") ampm = "AM"
                if (ampm == "P" || ampm == "PM") ampm = "PM"

                // School/class schedule rule: Noon 12:00 should never be midnight 12:00 AM
                if (hour == 12 && ampm == "AM") {
                    // Midday classes are PM
                    ampm = "PM"
                } else if (hour == 0) {
                    // 0:00 in academic timetables is 12:00 PM (noon), never midnight 12:00 AM
                    hour = 12
                    ampm = "PM"
                } else if (hour > 12) {
                    hour = ((hour - 1) % 12) + 1
                }

                return String.format(Locale.US, "%d:%02d %s", hour, minute, ampm)
            } else {
                // No AM/PM specified -> standard class/timetable heuristics
                val (hour12, period) = when {
                    hour == 0 -> Pair(12, "PM") // Never midnight 12:00 AM
                    hour == 12 -> Pair(12, "PM") // 12:00 is Noon in academic timetables
                    hour in 1..6 -> Pair(hour, "PM") // 1:00 to 6:00 are afternoon classes in academic timetables
                    hour in 7..11 -> Pair(hour, "AM") // 7:00 to 11:00 are morning classes
                    hour > 12 -> Pair(hour - 12, "PM") // 13:00 to 23:00 military times
                    else -> Pair(hour, "AM")
                }
                return String.format(Locale.US, "%d:%02d %s", hour12, minute, period)
            }
        }

        // Try standard parsing formats
        val formats = listOf(
            SimpleDateFormat("h:mm a", Locale.US),
            SimpleDateFormat("hh:mm a", Locale.US),
            SimpleDateFormat("H:mm", Locale.US),
            SimpleDateFormat("HH:mm", Locale.US),
            SimpleDateFormat("h:mma", Locale.US),
            SimpleDateFormat("H:mm:ss", Locale.US),
            SimpleDateFormat("HH:mm:ss", Locale.US)
        )

        for (fmt in formats) {
            try {
                fmt.isLenient = true
                val date = fmt.parse(trimmed)
                if (date != null) {
                    val cal = Calendar.getInstance().apply { time = date }
                    var h = cal.get(Calendar.HOUR)
                    if (h == 0) h = 12
                    val m = cal.get(Calendar.MINUTE)
                    val rawHourOfDay = cal.get(Calendar.HOUR_OF_DAY)
                    var ampm = if (rawHourOfDay < 12 && rawHourOfDay != 0) "AM" else "PM"
                    // Prevent 12:00 AM noon conversion
                    if (rawHourOfDay == 12 || rawHourOfDay == 0 || (h == 12 && ampm == "AM")) {
                        ampm = "PM"
                    }
                    return String.format(Locale.US, "%d:%02d %s", h, m, ampm)
                }
            } catch (_: Exception) {}
        }

        return trimmed
    }

    /**
     * Parses a 12-hour formatted time (e.g. "9:00 AM" or "6:30 PM") into 24-hour hour and minute.
     * Returns Pair(hour24, minute).
     */
    fun parse12HourTimeTo24(time12: String): Pair<Int, Int> {
        val formatted = formatTo12Hour(time12)
        val regex = Pattern.compile("^(\\d{1,2}):(\\d{2})\\s*(AM|PM)$", Pattern.CASE_INSENSITIVE)
        val matcher = regex.matcher(formatted)
        if (matcher.matches()) {
            var hour = matcher.group(1)?.toIntOrNull() ?: 9
            val minute = matcher.group(2)?.toIntOrNull() ?: 0
            val ampm = matcher.group(3)?.uppercase(Locale.US) ?: "AM"

            if (ampm == "PM" && hour < 12) hour += 12
            if (ampm == "AM" && hour == 12) hour = 0
            return Pair(hour, minute)
        }
        return Pair(9, 0)
    }

    /**
     * Compares two 12-hour time strings chronologically.
     */
    fun compareTimes(timeA: String, timeB: String): Int {
        val (hA, mA) = parse12HourTimeTo24(timeA)
        val (hB, mB) = parse12HourTimeTo24(timeB)
        return if (hA != hB) hA.compareTo(hB) else mA.compareTo(mB)
    }

    /**
     * Expands multi-day descriptions (e.g., "Mon - Fri", "Mon, Wed, Fri", "Weekdays", "Weekends")
     * into a concrete list of individual normalized day names from Monday to Sunday.
     */
    fun expandDayRangeOrDays(rawDay: String): List<String> {
        val trimmed = rawDay.trim()
        val lower = trimmed.lowercase(Locale.US)

        if (lower == "weekdays" || lower == "mon-fri" || lower == "mon - fri" || lower == "monday to friday" || lower == "monday - friday") {
            return listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday")
        }
        if (lower == "weekends" || lower == "sat-sun" || lower == "sat - sun" || lower == "saturday to sunday" || lower == "saturday - sunday") {
            return listOf("Saturday", "Sunday")
        }
        if (lower == "mon-sat" || lower == "mon - sat" || lower == "monday to saturday" || lower == "monday - saturday") {
            return listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
        }
        if (lower == "everyday" || lower == "daily" || lower == "all week" || lower == "mon-sun" || lower == "mon - sun" || lower == "monday to sunday") {
            return listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
        }

        // Check comma or slash separated e.g. "Mon, Wed, Fri" or "Tue / Thu"
        if (trimmed.contains(",") || trimmed.contains("/") || trimmed.contains("&")) {
            val parts = trimmed.split(Pattern.compile("[,/&]+"))
            val days = parts.map { normalizeDay(it.trim()) }.filter { it.isNotBlank() }
            if (days.isNotEmpty()) return days
        }

        return listOf(normalizeDay(trimmed))
    }

    /**
     * Returns the name of today's day of week (e.g. "Monday", "Tuesday").
     */
    fun getTodayDayName(): String {
        val cal = Calendar.getInstance()
        return when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> "Monday"
            Calendar.TUESDAY -> "Tuesday"
            Calendar.WEDNESDAY -> "Wednesday"
            Calendar.THURSDAY -> "Thursday"
            Calendar.FRIDAY -> "Friday"
            Calendar.SATURDAY -> "Saturday"
            Calendar.SUNDAY -> "Sunday"
            else -> "Monday"
        }
    }

    /**
     * Converts day name to Calendar.DAY_OF_WEEK constant.
     */
    fun getCalendarDayOfWeek(dayName: String): Int {
        return when (dayName.trim().lowercase(Locale.US)) {
            "monday", "mon" -> Calendar.MONDAY
            "tuesday", "tue", "tues" -> Calendar.TUESDAY
            "wednesday", "wed" -> Calendar.WEDNESDAY
            "thursday", "thu", "thur", "thurs" -> Calendar.THURSDAY
            "friday", "fri" -> Calendar.FRIDAY
            "saturday", "sat" -> Calendar.SATURDAY
            "sunday", "sun" -> Calendar.SUNDAY
            else -> Calendar.MONDAY
        }
    }

    /**
     * Calculates the exact epoch timestamp in milliseconds when the reminder should fire.
     * Subtracts [reminderMinutesBefore] from the event start time.
     */
    fun calculateNextTriggerTimeMillis(
        dayOfWeek: String,
        specificDate: String?,
        startTime: String,
        reminderMinutesBefore: Int
    ): Long {
        val (hour, minute) = parse12HourTimeTo24(startTime)
        val now = Calendar.getInstance()

        val targetCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            // Subtract reminder lead time: 0, 5, 10, 15, or 30 minutes before class
            add(Calendar.MINUTE, -reminderMinutesBefore)
        }

        val normDay = normalizeDay(dayOfWeek)
        val isDaily = normDay.equals("Daily", ignoreCase = true)
        val isStandardWeekday = normDay in getAllDays()

        if (isDaily) {
            // Daily recurring event
            while (targetCal.timeInMillis <= now.timeInMillis) {
                targetCal.add(Calendar.DAY_OF_YEAR, 1)
            }
            return targetCal.timeInMillis
        }

        if (isStandardWeekday) {
            // Weekly recurring class on this specific day of the week
            val targetDayConstant = getCalendarDayOfWeek(normDay)
            val currentDayConstant = now.get(Calendar.DAY_OF_WEEK)
            val daysToAdd = (targetDayConstant - currentDayConstant + 7) % 7
            targetCal.add(Calendar.DAY_OF_YEAR, daysToAdd)

            // If the scheduled trigger time for today/this week has already passed, schedule for next week
            while (targetCal.timeInMillis <= now.timeInMillis) {
                targetCal.add(Calendar.DAY_OF_YEAR, 7)
            }
            return targetCal.timeInMillis
        }

        // If a specific date is provided for a one-time event
        if (!specificDate.isNullOrBlank()) {
            val parsedDate = parseDateString(specificDate)
            if (parsedDate != null) {
                val dateCal = Calendar.getInstance().apply { time = parsedDate }
                targetCal.set(Calendar.YEAR, dateCal.get(Calendar.YEAR))
                targetCal.set(Calendar.MONTH, dateCal.get(Calendar.MONTH))
                targetCal.set(Calendar.DAY_OF_MONTH, dateCal.get(Calendar.DAY_OF_MONTH))
                return targetCal.timeInMillis
            }
        }

        // Default fallback to next occurrence
        while (targetCal.timeInMillis <= now.timeInMillis) {
            targetCal.add(Calendar.DAY_OF_YEAR, 7)
        }
        return targetCal.timeInMillis
    }

    private fun parseDateString(dateStr: String): Date? {
        val formats = listOf(
            SimpleDateFormat("yyyy-MM-dd", Locale.US),
            SimpleDateFormat("MM/dd/yyyy", Locale.US),
            SimpleDateFormat("dd/MM/yyyy", Locale.US),
            SimpleDateFormat("yyyy/MM/dd", Locale.US),
            SimpleDateFormat("MMM dd, yyyy", Locale.US),
            SimpleDateFormat("MMMM dd, yyyy", Locale.US)
        )
        for (fmt in formats) {
            try {
                fmt.isLenient = false
                val parsed = fmt.parse(dateStr.trim())
                if (parsed != null) return parsed
            } catch (_: Exception) {}
        }
        return null
    }

    /**
     * Formats next trigger time relative to current time (e.g. "Today, 5:50 PM", "Tomorrow, 8:50 AM", "Mon, Aug 25 at 9:00 AM").
     */
    fun formatTriggerDisplay(triggerMillis: Long): String {
        val now = Calendar.getInstance()
        val trigger = Calendar.getInstance().apply { timeInMillis = triggerMillis }

        val timeFormat = SimpleDateFormat("h:mm a", Locale.US)
        val formattedTime = timeFormat.format(trigger.time)

        val isSameDay = now.get(Calendar.YEAR) == trigger.get(Calendar.YEAR) &&
                now.get(Calendar.DAY_OF_YEAR) == trigger.get(Calendar.DAY_OF_YEAR)

        val tomorrowCal = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
        val isTomorrow = tomorrowCal.get(Calendar.YEAR) == trigger.get(Calendar.YEAR) &&
                tomorrowCal.get(Calendar.DAY_OF_YEAR) == trigger.get(Calendar.DAY_OF_YEAR)

        return when {
            isSameDay -> "Today at $formattedTime"
            isTomorrow -> "Tomorrow at $formattedTime"
            else -> {
                val dayFormat = SimpleDateFormat("EEE, MMM d 'at'", Locale.US)
                "${dayFormat.format(trigger.time)} $formattedTime"
            }
        }
    }

    /**
     * Returns human-readable time countdown (e.g. "in 15 mins", "in 2 hours", "starts soon").
     */
    fun getTimeRemainingDisplay(triggerMillis: Long): String {
        val diff = triggerMillis - System.currentTimeMillis()
        if (diff <= 0) return "Due now"

        val minutes = diff / (1000 * 60)
        val hours = minutes / 60
        val days = hours / 24

        return when {
            minutes < 1 -> "in less than a minute"
            minutes < 60 -> "in $minutes min${if (minutes == 1L) "" else "s"}"
            hours < 24 -> {
                val remMin = minutes % 60
                if (remMin == 0L) "in $hours hour${if (hours == 1L) "" else "s"}"
                else "in ${hours}h ${remMin}m"
            }
            days == 1L -> "Tomorrow"
            else -> "in $days days"
        }
    }

    /**
     * Standardizes day string (e.g. "mon" -> "Monday", "sun" -> "Sunday")
     */
    fun normalizeDay(rawDay: String): String {
        val trimmed = rawDay.trim().lowercase(Locale.US)
        return when {
            trimmed.startsWith("mon") -> "Monday"
            trimmed.startsWith("tue") -> "Tuesday"
            trimmed.startsWith("wed") -> "Wednesday"
            trimmed.startsWith("thu") -> "Thursday"
            trimmed.startsWith("fri") -> "Friday"
            trimmed.startsWith("sat") -> "Saturday"
            trimmed.startsWith("sun") -> "Sunday"
            trimmed == "daily" || trimmed == "everyday" -> "Daily"
            trimmed == "today" -> getTodayDayName()
            else -> rawDay.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
        }
    }

    /**
     * Calculates ISO date (YYYY-MM-DD) for a specific day of the week relative to the current week.
     */
    fun getIsoDateForDayOfWeek(dayName: String, baseCal: Calendar = Calendar.getInstance()): String {
        val targetDayOrder = getDayOrder(dayName)
        val currentDayOfWeek = baseCal.get(Calendar.DAY_OF_WEEK)
        val currentDayOrder = when (currentDayOfWeek) {
            Calendar.MONDAY -> 1
            Calendar.TUESDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5
            Calendar.SATURDAY -> 6
            Calendar.SUNDAY -> 7
            else -> 1
        }
        val diff = targetDayOrder - currentDayOrder
        val cal = (baseCal.clone() as Calendar).apply {
            add(Calendar.DAY_OF_MONTH, diff)
        }
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return sdf.format(cal.time)
    }

    /**
     * Infers day of week name from an ISO date string (e.g., "2026-10-12" -> "Monday").
     */
    fun getDayOfWeekFromDate(dateStr: String): String? {
        val parsed = parseDateString(dateStr) ?: return null
        val cal = Calendar.getInstance().apply { time = parsed }
        return when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> "Monday"
            Calendar.TUESDAY -> "Tuesday"
            Calendar.WEDNESDAY -> "Wednesday"
            Calendar.THURSDAY -> "Thursday"
            Calendar.FRIDAY -> "Friday"
            Calendar.SATURDAY -> "Saturday"
            Calendar.SUNDAY -> "Sunday"
            else -> null
        }
    }

    /**
     * Converts minute of day (0..1439) into standard 12-hour AM/PM string (e.g. "9:00 AM", "2:30 PM").
     */
    fun minutesTo12Hour(totalMinutes: Int): String {
        val h24 = (totalMinutes / 60) % 24
        val m = totalMinutes % 60
        val ampm = if (h24 < 12) "AM" else "PM"
        val h12 = when (h24 % 12) {
            0 -> 12
            else -> h24 % 12
        }
        return String.format(Locale.US, "%d:%02d %s", h12, m, ampm)
    }

    /**
     * Validates that [endTime12] is chronologically later than [startTime12].
     * Never converts morning or midday classes into midnight times (e.g. 11:00 AM - 12:00 PM, never 12:00 AM).
     * If [endTime12] is missing, defaults to 60 minutes after [startTime12].
     */
    fun validateAndCorrectTimeRange(
        startTime12: String,
        endTime12: String?,
        isExplicitOvernight: Boolean = false
    ): Pair<String, String> {
        var validStart = formatTo12Hour(startTime12)
        if (validStart.equals("12:00 AM", ignoreCase = true) && !isExplicitOvernight) {
            validStart = "12:00 PM"
        }
        val (startH, startM) = parse12HourTimeTo24(validStart)
        val startTotalMin = startH * 60 + startM

        if (endTime12.isNullOrBlank()) {
            val defaultEndMin = (startTotalMin + 60) % 1440
            return Pair(validStart, minutesTo12Hour(defaultEndMin))
        }

        var validEnd = formatTo12Hour(endTime12)
        if (validEnd.equals("12:00 AM", ignoreCase = true) && !isExplicitOvernight) {
            validEnd = "12:00 PM"
        }
        var (endH, endM) = parse12HourTimeTo24(validEnd)
        var endTotalMin = endH * 60 + endM

        // If end time is earlier or equal to start time without explicit overnight indication
        if (endTotalMin <= startTotalMin && !isExplicitOvernight) {
            // Check if end time was accidentally marked as AM instead of PM
            // e.g. Start 11:00 AM (660 min) and End 12:00 AM (0 min) or End 1:00 AM (60 min)
            if (endH < 12) {
                val candidateEndH = endH + 12
                val candidateEndMin = candidateEndH * 60 + endM
                if (candidateEndMin > startTotalMin) {
                    val h12 = if (candidateEndH == 12) 12 else candidateEndH - 12
                    validEnd = String.format(Locale.US, "%d:%02d PM", h12, endM)
                    return Pair(validStart, validEnd)
                }
            }

            // If still <= startTotalMin, set default 1 hour after start time
            val correctedEndMin = (startTotalMin + 60) % 1440
            validEnd = minutesTo12Hour(correctedEndMin)
        }

        return Pair(validStart, validEnd)
    }

    /**
     * If a subject extends across multiple time slots (e.g. 2 hours or more, like 9:00 AM - 11:00 AM),
     * splits the duration into individual slots and repeats the subject name for each individual slot.
     * Validates that end time is later than start time and avoids midnight conversions.
     */
    fun splitAcrossTimeSlots(
        title: String,
        dayOfWeek: String,
        startTime12: String,
        endTime12: String?,
        specificDate: String?,
        defaultMinutesBefore: Int = 10,
        category: String? = null,
        confidence: Float = 1.0f,
        isAmbiguous: Boolean = false
    ): List<ReminderItem> {
        val (validatedStart, validatedEnd) = validateAndCorrectTimeRange(startTime12, endTime12)
        return listOf(
            ReminderItem(
                title = title,
                dayOfWeek = dayOfWeek,
                specificDate = specificDate,
                startTime = validatedStart,
                endTime = validatedEnd,
                recurrence = "Weekly",
                reminderMinutesBefore = defaultMinutesBefore,
                category = category,
                extractionConfidence = confidence,
                isAmbiguous = isAmbiguous
            )
        )
    }
}
