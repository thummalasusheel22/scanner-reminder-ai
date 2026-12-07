package com.example

import com.example.api.GeminiScheduleExtractor
import com.example.model.ReminderItem
import com.example.util.TimeUtils
import org.json.JSONObject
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
class GeminiScheduleExtractorTest {

    @Test
    fun testTimetableMondayThroughSaturdayWithRepeatedSubjectsAndSundayEmpty() {
        // Timetable with:
        // - Monday: Mathematics (9:00 AM), Physics Lab (2:00 PM)
        // - Tuesday: Chemistry (9:00 AM), Computer Science (10:00 AM)
        // - Wednesday: Mathematics (9:00 AM) [repeated from Monday], Data Structures (1:00 PM)
        // - Thursday: Operating Systems (9:00 AM), OS Lab (10:00 AM - 12:00 PM multi-slot)
        // - Friday: Computer Networks (9:00 AM), Physics Lab (2:00 PM) [repeated from Monday]
        // - Saturday: Technical Seminar (9:30 AM - 11:00 AM)
        // - Sunday: EMPTY (no classes scheduled)
        val jsonPayload = """
        {
          "candidates": [
            {
              "content": {
                "parts": [
                  {
                    "text": "{\n  \"timetable\": [\n    {\n      \"id\": 1,\n      \"dayOfWeek\": \"Monday\",\n      \"subject\": \"Mathematics\",\n      \"startTime\": \"9:00 AM\",\n      \"endTime\": \"10:00 AM\",\n      \"reminderLeadTime\": 10,\n      \"extractionConfidence\": 0.98,\n      \"isAmbiguous\": false\n    },\n    {\n      \"id\": 2,\n      \"dayOfWeek\": \"Monday\",\n      \"subject\": \"Physics Lab\",\n      \"startTime\": \"2:00 PM\",\n      \"endTime\": \"3:00 PM\",\n      \"reminderLeadTime\": 10,\n      \"extractionConfidence\": 0.95,\n      \"isAmbiguous\": false\n    },\n    {\n      \"id\": 3,\n      \"dayOfWeek\": \"Tuesday\",\n      \"subject\": \"Chemistry\",\n      \"startTime\": \"9:00 AM\",\n      \"endTime\": \"10:00 AM\",\n      \"reminderLeadTime\": 10,\n      \"extractionConfidence\": 0.97,\n      \"isAmbiguous\": false\n    },\n    {\n      \"id\": 4,\n      \"dayOfWeek\": \"Tuesday\",\n      \"subject\": \"Computer Science\",\n      \"startTime\": \"10:00 AM\",\n      \"endTime\": \"11:00 AM\",\n      \"reminderLeadTime\": 10,\n      \"extractionConfidence\": 0.99,\n      \"isAmbiguous\": false\n    },\n    {\n      \"id\": 5,\n      \"dayOfWeek\": \"Wednesday\",\n      \"subject\": \"Mathematics\",\n      \"startTime\": \"9:00 AM\",\n      \"endTime\": \"10:00 AM\",\n      \"reminderLeadTime\": 10,\n      \"extractionConfidence\": 0.98,\n      \"isAmbiguous\": false\n    },\n    {\n      \"id\": 6,\n      \"dayOfWeek\": \"Wednesday\",\n      \"subject\": \"Data Structures\",\n      \"startTime\": \"1:00 PM\",\n      \"endTime\": \"2:00 PM\",\n      \"reminderLeadTime\": 10,\n      \"extractionConfidence\": 0.96,\n      \"isAmbiguous\": false\n    },\n    {\n      \"id\": 7,\n      \"dayOfWeek\": \"Thursday\",\n      \"subject\": \"Operating Systems\",\n      \"startTime\": \"9:00 AM\",\n      \"endTime\": \"10:00 AM\",\n      \"reminderLeadTime\": 10,\n      \"extractionConfidence\": 0.95,\n      \"isAmbiguous\": false\n    },\n    {\n      \"id\": 8,\n      \"dayOfWeek\": \"Thursday\",\n      \"subject\": \"OS Lab\",\n      \"startTime\": \"10:00 AM\",\n      \"endTime\": \"12:00 PM\",\n      \"reminderLeadTime\": 10,\n      \"extractionConfidence\": 0.92,\n      \"isAmbiguous\": false\n    },\n    {\n      \"id\": 9,\n      \"dayOfWeek\": \"Friday\",\n      \"subject\": \"Computer Networks\",\n      \"startTime\": \"9:00 AM\",\n      \"endTime\": \"10:00 AM\",\n      \"reminderLeadTime\": 10,\n      \"extractionConfidence\": 0.97,\n      \"isAmbiguous\": false\n    },\n    {\n      \"id\": 10,\n      \"dayOfWeek\": \"Friday\",\n      \"subject\": \"Physics Lab\",\n      \"startTime\": \"2:00 PM\",\n      \"endTime\": \"3:00 PM\",\n      \"reminderLeadTime\": 10,\n      \"extractionConfidence\": 0.94,\n      \"isAmbiguous\": false\n    },\n    {\n      \"id\": 11,\n      \"dayOfWeek\": \"Saturday\",\n      \"subject\": \"Technical Seminar\",\n      \"startTime\": \"9:30 AM\",\n      \"endTime\": \"11:00 AM\",\n      \"reminderLeadTime\": 15,\n      \"extractionConfidence\": 0.90,\n      \"isAmbiguous\": false\n    }\n  ]\n}"
                  }
                ]
              }
            }
          ]
        }
        """.trimIndent()

        val parsed = GeminiScheduleExtractor.parseGeminiResponse(jsonPayload, defaultMinutesBefore = 10)
        assertTrue(parsed.isNotEmpty())

        val daysWithClasses = parsed.map { it.dayOfWeek }.toSet()

        // Verify Monday through Saturday are present
        assertTrue("Monday must be present", daysWithClasses.contains("Monday"))
        assertTrue("Tuesday must be present", daysWithClasses.contains("Tuesday"))
        assertTrue("Wednesday must be present", daysWithClasses.contains("Wednesday"))
        assertTrue("Thursday must be present", daysWithClasses.contains("Thursday"))
        assertTrue("Friday must be present", daysWithClasses.contains("Friday"))
        assertTrue("Saturday must be present", daysWithClasses.contains("Saturday"))

        // Verify Sunday is EMPTY (no classes generated/copied)
        assertFalse("Sunday must be completely empty with no classes", daysWithClasses.contains("Sunday"))
        val sundayItems = parsed.filter { it.dayOfWeek == "Sunday" }
        assertEquals(0, sundayItems.size)

        // Verify repeated subjects appear on multiple distinct days
        // Mathematics appears on Monday and Wednesday
        val mondayMath = parsed.filter { it.dayOfWeek == "Monday" && it.title == "Mathematics" }
        val wednesdayMath = parsed.filter { it.dayOfWeek == "Wednesday" && it.title == "Mathematics" }
        assertEquals(1, mondayMath.size)
        assertEquals("9:00 AM", mondayMath[0].startTime)
        assertEquals(1, wednesdayMath.size)
        assertEquals("9:00 AM", wednesdayMath[0].startTime)

        // Physics Lab appears on Monday and Friday
        val mondayPhysics = parsed.filter { it.dayOfWeek == "Monday" && it.title == "Physics Lab" }
        val fridayPhysics = parsed.filter { it.dayOfWeek == "Friday" && it.title == "Physics Lab" }
        assertEquals(1, mondayPhysics.size)
        assertEquals("2:00 PM", mondayPhysics[0].startTime)
        assertEquals(1, fridayPhysics.size)
        assertEquals("2:00 PM", fridayPhysics[0].startTime)

        // Verify 2-hour multi-slot OS Lab is split into two individual 1-hour slots
        val thursdayOSLab = parsed.filter { it.dayOfWeek == "Thursday" && it.title == "OS Lab" }
        assertEquals(2, thursdayOSLab.size)
        assertEquals("10:00 AM", thursdayOSLab[0].startTime)
        assertEquals("11:00 AM", thursdayOSLab[0].endTime)
        assertEquals("11:00 AM", thursdayOSLab[1].startTime)
        assertEquals("12:00 PM", thursdayOSLab[1].endTime)

        // Verify end times are chronologically later than start times
        for (item in parsed) {
            val (startH, startM) = TimeUtils.parse12HourTimeTo24(item.startTime)
            val endStr = item.endTime
            assertNotNull(endStr)
            val (endH, endM) = TimeUtils.parse12HourTimeTo24(endStr!!)
            val startMin = startH * 60 + startM
            val endMin = endH * 60 + endM
            assertTrue("End time ($endStr) must be later than start time (${item.startTime}) for ${item.title}", endMin > startMin)
        }
    }

    @Test
    fun testTimeHandlingNoonAndMidnightValidation() {
        // 12:00 in academic timetables is 12:00 PM (Noon), never 12:00 AM (midnight)
        assertEquals("12:00 PM", TimeUtils.formatTo12Hour("12:00"))
        assertEquals("12:00 PM", TimeUtils.formatTo12Hour("12:00 PM"))
        assertEquals("12:00 PM", TimeUtils.formatTo12Hour("12:00 AM"))

        // Morning classes remain AM and never become midnight
        assertEquals("9:00 AM", TimeUtils.formatTo12Hour("09:00"))
        assertEquals("8:30 AM", TimeUtils.formatTo12Hour("8:30"))
        assertEquals("10:15 AM", TimeUtils.formatTo12Hour("10:15"))

        // Afternoon classes
        assertEquals("1:30 PM", TimeUtils.formatTo12Hour("13:30"))
        assertEquals("2:00 PM", TimeUtils.formatTo12Hour("14:00"))

        // Validate time range: 11:00 AM - 12:00 PM
        val (start, end) = TimeUtils.validateAndCorrectTimeRange("11:00 AM", "12:00")
        assertEquals("11:00 AM", start)
        assertEquals("12:00 PM", end)
    }

    @Test
    fun testStructuredJsonSchemaOutput() {
        val items = listOf(
            ReminderItem(
                id = 101,
                title = "Mathematics",
                dayOfWeek = "Monday",
                startTime = "9:00 AM",
                endTime = "10:00 AM",
                reminderMinutesBefore = 10,
                extractionConfidence = 0.98f,
                isAmbiguous = false
            ),
            ReminderItem(
                id = 102,
                title = "Physics Lab",
                dayOfWeek = "Monday",
                startTime = "10:00 AM",
                endTime = "11:00 AM",
                reminderMinutesBefore = 15,
                extractionConfidence = 0.60f,
                isAmbiguous = true
            )
        )

        val jsonStr = GeminiScheduleExtractor.formatItemsToJson(items)
        val jsonRoot = JSONObject(jsonStr)
        val timetableArray = jsonRoot.getJSONArray("timetable")
        assertEquals(2, timetableArray.length())

        val firstObj = timetableArray.getJSONObject(0)
        assertEquals(101L, firstObj.getLong("id"))
        assertEquals("Monday", firstObj.getString("dayOfWeek"))
        assertEquals("Mathematics", firstObj.getString("subject"))
        assertEquals("9:00 AM", firstObj.getString("startTime"))
        assertEquals("10:00 AM", firstObj.getString("endTime"))
        assertEquals(10, firstObj.getInt("reminderLeadTime"))
        assertEquals(0.98, firstObj.getDouble("extractionConfidence"), 0.01)
        assertFalse(firstObj.getBoolean("isAmbiguous"))

        val secondObj = timetableArray.getJSONObject(1)
        assertEquals(102L, secondObj.getLong("id"))
        assertEquals(0.60, secondObj.getDouble("extractionConfidence"), 0.01)
        assertTrue(secondObj.getBoolean("isAmbiguous"))
    }

    @Test
    fun testSaturdayGenuinelyContainsAllClassesPreserved() {
        // Timetable where Saturday legitimately contains all classes (e.g. weekend executive program)
        val jsonPayload = """
        {
          "candidates": [
            {
              "content": {
                "parts": [
                  {
                    "text": "{\n  \"timetable\": [\n    {\n      \"id\": 1,\n      \"dayOfWeek\": \"Saturday\",\n      \"subject\": \"Executive Management\",\n      \"startTime\": \"9:00 AM\",\n      \"endTime\": \"11:00 AM\",\n      \"reminderLeadTime\": 15,\n      \"extractionConfidence\": 0.98,\n      \"isAmbiguous\": false\n    },\n    {\n      \"id\": 2,\n      \"dayOfWeek\": \"Saturday\",\n      \"subject\": \"Advanced Financial Analysis\",\n      \"startTime\": \"11:30 AM\",\n      \"endTime\": \"1:30 PM\",\n      \"reminderLeadTime\": 15,\n      \"extractionConfidence\": 0.96,\n      \"isAmbiguous\": false\n    },\n    {\n      \"id\": 3,\n      \"dayOfWeek\": \"Saturday\",\n      \"subject\": \"Case Study Workshop\",\n      \"startTime\": \"2:00 PM\",\n      \"endTime\": \"4:00 PM\",\n      \"reminderLeadTime\": 10,\n      \"extractionConfidence\": 0.95,\n      \"isAmbiguous\": false\n    }\n  ]\n}"
                  }
                ]
              }
            }
          ]
        }
        """.trimIndent()

        val parsed = GeminiScheduleExtractor.parseGeminiResponse(jsonPayload, defaultMinutesBefore = 10)
        // With 2-hour multi-slots split into 1-hour slots:
        assertTrue(parsed.isNotEmpty())
        for (item in parsed) {
            assertEquals("Saturday", item.dayOfWeek)
        }
        val days = parsed.map { it.dayOfWeek }.toSet()
        assertEquals(setOf("Saturday"), days)
    }

    @Test
    fun testWeekdayCountersMatchActualExtractedRecords() {
        val testDrafts = listOf(
            ReminderItem(id = 1, title = "Math", dayOfWeek = "Monday", startTime = "9:00 AM"),
            ReminderItem(id = 2, title = "Physics", dayOfWeek = "Monday", startTime = "10:00 AM"),
            ReminderItem(id = 3, title = "Chemistry", dayOfWeek = "Tuesday", startTime = "9:00 AM"),
            ReminderItem(id = 4, title = "CS", dayOfWeek = "Wednesday", startTime = "9:00 AM"),
            ReminderItem(id = 5, title = "History", dayOfWeek = "Thursday", startTime = "9:00 AM"),
            ReminderItem(id = 6, title = "English", dayOfWeek = "Friday", startTime = "9:00 AM"),
            ReminderItem(id = 7, title = "Seminar", dayOfWeek = "Saturday", startTime = "10:00 AM")
        )

        val allWeekDays = TimeUtils.getAllDays()
        val countsByDay = allWeekDays.associateWith { day ->
            testDrafts.count { TimeUtils.normalizeDay(it.dayOfWeek).equals(day, ignoreCase = true) }
        }

        assertEquals(2, countsByDay["Monday"])
        assertEquals(1, countsByDay["Tuesday"])
        assertEquals(1, countsByDay["Wednesday"])
        assertEquals(1, countsByDay["Thursday"])
        assertEquals(1, countsByDay["Friday"])
        assertEquals(1, countsByDay["Saturday"])
        assertEquals(0, countsByDay["Sunday"]) // Sunday has 0 classes scheduled
    }
}

