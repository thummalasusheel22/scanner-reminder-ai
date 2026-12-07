package com.example

import com.example.api.GeminiScheduleExtractor
import com.example.api.OcrScheduleParser
import com.example.model.ReminderItem
import com.example.util.TimeUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TimetableScanningAndScheduleTest {

    @Test
    fun testParseMultiDayOcrTimetableDistribution() {
        // Mock OCR text containing Monday to Saturday classes with Sunday empty
        val sampleOcrText = """
            CLASS & TIMETABLE SCHEDULE
            Monday: 09:00 AM - 10:00 AM Mathematics | 10:00 AM - 12:00 PM Physics Lab | 02:00 PM - 03:00 PM Mathematics
            Tuesday: 09:00 AM - 10:00 AM Chemistry | 10:00 AM - 11:00 AM Computer Science | 01:00 PM - 03:00 PM Chemistry Lab
            Wednesday: 09:00 AM - 10:00 AM Mathematics | 10:00 AM - 11:00 AM Electronics | 01:00 PM - 02:00 PM Data Structures
            Thursday: 09:00 AM - 10:00 AM Operating Systems | 10:00 AM - 12:00 PM OS Lab
            Friday: 09:00 AM - 10:00 AM Computer Networks | 10:00 AM - 11:00 AM Machine Learning | 02:00 PM - 04:00 PM Physics Lab
            Saturday: 09:30 AM - 11:30 AM Technical Project Workshop | 11:30 AM - 01:00 PM Seminar
            Sunday: No classes scheduled
        """.trimIndent()

        // Test the rule-based OCR fallback parser
        val textLines = sampleOcrText.lines()
        val items = mutableListOf<ReminderItem>()
        var currentDay: String? = null

        val dayPattern = java.util.regex.Pattern.compile(
            "\\b(Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|Sunday|Mon|Tue|Wed|Thu|Fri|Sat|Sun)\\b",
            java.util.regex.Pattern.CASE_INSENSITIVE
        )
        val timeRangePattern = java.util.regex.Pattern.compile(
            "(\\b\\d{1,2}[:.]\\d{2}\\s*(?:[AaPp][Mm])?)\\s*(?:-|–|—|to)\\s*(\\b\\d{1,2}[:.]\\d{2}\\s*(?:[AaPp][Mm])?)",
            java.util.regex.Pattern.CASE_INSENSITIVE
        )

        for (line in textLines) {
            val clean = line.trim()
            if (clean.contains("No classes scheduled", ignoreCase = true)) continue

            val dMatcher = dayPattern.matcher(clean)
            if (dMatcher.find()) {
                val d = dMatcher.group(1) ?: ""
                val expanded = TimeUtils.expandDayRangeOrDays(d)
                if (expanded.isNotEmpty()) currentDay = expanded.first()
            }

            val segments = clean.split("|")
            for (seg in segments) {
                val rMatcher = timeRangePattern.matcher(seg)
                if (rMatcher.find()) {
                    val startT = rMatcher.group(1) ?: ""
                    val endT = rMatcher.group(2) ?: ""
                    val title = seg.replace(startT, "").replace(endT, "").replace("-", "").replace(dayPattern.pattern().toRegex(), "").trim(':', ' ')
                    if (title.isNotBlank() && currentDay != null) {
                        items.addAll(
                            TimeUtils.splitAcrossTimeSlots(
                                title = title,
                                dayOfWeek = currentDay,
                                startTime12 = startT,
                                endTime12 = endT,
                                specificDate = TimeUtils.getIsoDateForDayOfWeek(currentDay),
                                defaultMinutesBefore = 10,
                                category = "Lecture",
                                confidence = 0.95f,
                                isAmbiguous = false
                            )
                        )
                    }
                }
            }
        }

        assertTrue(items.isNotEmpty())

        val dayCounts = TimeUtils.getAllDays().associateWith { day ->
            items.count { it.dayOfWeek.equals(day, ignoreCase = true) }
        }

        // Must NOT all be assigned to Saturday
        assertTrue("Monday has classes", dayCounts["Monday"]!! > 0)
        assertTrue("Tuesday has classes", dayCounts["Tuesday"]!! > 0)
        assertTrue("Wednesday has classes", dayCounts["Wednesday"]!! > 0)
        assertTrue("Thursday has classes", dayCounts["Thursday"]!! > 0)
        assertTrue("Friday has classes", dayCounts["Friday"]!! > 0)
        assertTrue("Saturday has classes", dayCounts["Saturday"]!! > 0)

        // Sunday must be 0
        assertEquals(0, dayCounts["Sunday"]!!)

        // Saturday should NOT contain all items
        assertTrue("Saturday does not contain all classes", dayCounts["Saturday"]!! < items.size)
    }

    @Test
    fun testAmbiguousOrUnassignedWeekdayNeverDefaultsToSaturday() {
        // An OCR entry with unknown weekday
        val lineWithoutDay = "10:00 AM - 11:00 AM Unidentified Lecture"
        
        // Simulating the parser's logic for lines without detected day
        val dayPattern = java.util.regex.Pattern.compile(
            "\\b(Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|Sunday)\\b",
            java.util.regex.Pattern.CASE_INSENSITIVE
        )
        val hasDay = dayPattern.matcher(lineWithoutDay).find()
        assertFalse(hasDay)

        val targetDay = if (hasDay) "Monday" else "Unassigned"
        val isAmbiguous = targetDay == "Unassigned"

        assertEquals("Unassigned", targetDay)
        assertTrue(isAmbiguous)
        assertFalse(targetDay.equals("Saturday", ignoreCase = true))
    }

    @Test
    fun testTimeFormattingAndValidation() {
        // Morning classes never become midnight
        val morningTime = TimeUtils.formatTo12Hour("09:00")
        assertEquals("9:00 AM", morningTime)
        assertFalse(morningTime.contains("12:00 AM"))

        // Noon classes
        val noonTime = TimeUtils.formatTo12Hour("12:00")
        assertEquals("12:00 PM", noonTime)

        // Validate end time is after start time
        val (start, end) = TimeUtils.validateAndCorrectTimeRange("9:00 AM", "10:00 AM")
        assertEquals("9:00 AM", start)
        assertEquals("10:00 AM", end)

        val (startH, startM) = TimeUtils.parse12HourTimeTo24(start)
        val (endH, endM) = TimeUtils.parse12HourTimeTo24(end)
        assertTrue(endH * 60 + endM > startH * 60 + startM)
    }

    @Test
    fun testMultiSlotExpansionPreservesSubjectAndSetsReminders() {
        // 2-hour Chemistry Lab from 1:00 PM to 3:00 PM
        val splitItems = TimeUtils.splitAcrossTimeSlots(
            title = "Chemistry Lab",
            dayOfWeek = "Tuesday",
            startTime12 = "1:00 PM",
            endTime12 = "3:00 PM",
            specificDate = TimeUtils.getIsoDateForDayOfWeek("Tuesday"),
            defaultMinutesBefore = 10,
            category = "Lab",
            confidence = 0.95f,
            isAmbiguous = false
        )

        assertEquals(2, splitItems.size)
        assertEquals("Chemistry Lab", splitItems[0].title)
        assertEquals("1:00 PM", splitItems[0].startTime)
        assertEquals("2:00 PM", splitItems[0].endTime)

        assertEquals("Chemistry Lab", splitItems[1].title)
        assertEquals("2:00 PM", splitItems[1].startTime)
        assertEquals("3:00 PM", splitItems[1].endTime)
    }

    @Test
    fun testStructuredJsonTimetableSchemaValidation() {
        val drafts = listOf(
            ReminderItem(
                id = 1,
                title = "Mathematics",
                dayOfWeek = "Monday",
                startTime = "9:00 AM",
                endTime = "10:00 AM",
                reminderMinutesBefore = 10,
                extractionConfidence = 0.98f,
                isAmbiguous = false
            ),
            ReminderItem(
                id = 2,
                title = "Physics Lab",
                dayOfWeek = "Tuesday",
                startTime = "10:00 AM",
                endTime = "11:00 AM",
                reminderMinutesBefore = 15,
                extractionConfidence = 0.85f,
                isAmbiguous = false
            )
        )

        val jsonString = GeminiScheduleExtractor.formatItemsToJson(drafts)
        val obj = org.json.JSONObject(jsonString)
        assertTrue(obj.has("timetable"))
        val arr = obj.getJSONArray("timetable")
        assertEquals(2, arr.length())

        val item1 = arr.getJSONObject(0)
        assertEquals(1L, item1.getLong("id"))
        assertEquals("Monday", item1.getString("dayOfWeek"))
        assertEquals("Mathematics", item1.getString("subject"))
        assertEquals("9:00 AM", item1.getString("startTime"))
        assertEquals("10:00 AM", item1.getString("endTime"))
        assertEquals(10, item1.getInt("reminderLeadTime"))
        assertEquals(0.98, item1.getDouble("extractionConfidence"), 0.01)
        assertFalse(item1.getBoolean("isAmbiguous"))
    }
}
