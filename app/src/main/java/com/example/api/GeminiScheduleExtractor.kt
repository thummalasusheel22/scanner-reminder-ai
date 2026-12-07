package com.example.api

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import com.example.model.ReminderItem
import com.example.util.TimeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

object GeminiScheduleExtractor {

    private const val TAG = "GeminiScheduleExtractor"
    private const val MODEL_NAME = "gemini-2.5-flash"
    private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models/$MODEL_NAME:generateContent"

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(60, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    private val ALL_WEEKDAYS = setOf(
        "Monday",
        "Tuesday",
        "Wednesday",
        "Thursday",
        "Friday",
        "Saturday",
        "Sunday"
    )

    sealed class ExtractionResult {
        data class Success(
            val items: List<ReminderItem>,
            val rawSummary: String,
            val jsonObjectString: String
        ) : ExtractionResult()

        data class Error(val message: String, val isApiKeyMissing: Boolean = false) : ExtractionResult()
    }

    /**
     * Extracts exact timetable schedule details identifying all days of the week,
     * specific time slots, and subject names.
     * Automatically assigns repeating subjects to separate, specific time slots and
     * sets an automated reminder for each individual slot.
     */
    suspend fun extractScheduleFromImage(
        bitmap: Bitmap,
        defaultMinutesBefore: Int = 10,
        context: Context? = null
    ): ExtractionResult = withContext(Dispatchers.IO) {
        val enhancedBitmap = preprocessBlurryImage(bitmap)

        val ocrVisionText = try {
            OcrScheduleParser.recognizeText(enhancedBitmap)
        } catch (e: Exception) {
            Log.w(TAG, "OCR recognition exception: ${e.message}")
            null
        }
        val ocrItems = OcrScheduleParser.parseOcrTextToSchedule(ocrVisionText, defaultMinutesBefore)
            .filter { it.dayOfWeek in ALL_WEEKDAYS || it.dayOfWeek.equals("Unassigned", ignoreCase = true) }
            .map { item ->
                if (item.dayOfWeek in ALL_WEEKDAYS) {
                    item.copy(specificDate = TimeUtils.getIsoDateForDayOfWeek(item.dayOfWeek))
                } else {
                    item.copy(isAmbiguous = true)
                }
            }
        val ocrRawText = ocrVisionText?.text ?: ""

        val apiKey = BuildConfig.GEMINI_API_KEY
        if (apiKey.isBlank() || apiKey == "MY_GEMINI_API_KEY") {
            Log.w(TAG, "GEMINI_API_KEY is not configured, utilizing OCR engine")
            if (ocrItems.isNotEmpty()) {
                val jsonString = formatItemsToJson(ocrItems)
                return@withContext ExtractionResult.Success(
                    items = ocrItems,
                    rawSummary = "Detected ${ocrItems.size} items via Timetable OCR Scanner",
                    jsonObjectString = jsonString
                )
            } else {
                return@withContext ExtractionResult.Error(
                    message = "No timetable text detected. Please ensure the timetable is visible or configure GEMINI_API_KEY.",
                    isApiKeyMissing = true
                )
            }
        }

        try {
            val base64Image = bitmapToBase64(enhancedBitmap)
            val ocrContextText = if (ocrRawText.isNotBlank()) {
                "\n\nPre-extracted OCR hints:\n\"\"\"\n${ocrRawText.take(1500)}\n\"\"\""
            } else ""

            val prompt = """
                Extract the exact timetable schedule from this image using advanced OCR, table structure analysis, and NLP.
                
                $ocrContextText
                
                CRITICAL EXTRACTION REQUIREMENTS:
                1. TABLE STRUCTURE & DAY COLUMNS:
                   - Identify all day headings present: Monday, Tuesday, Wednesday, Thursday, Friday, Saturday, and Sunday.
                   - Detect whether days are arranged as columns (with time slots as rows) or as rows (with time slots as columns).
                   - Process EVERY detected day column/row independently.
                   - NEVER assume that all classes belong to a single day or the currently selected day.
                   - Include all extracted entries for every day.
                   - If a day contains no classes, do NOT generate missing classes or copy classes from another day.
                   - Assign each class to the exact day column and time row where its cell physically appears.
                
                2. CELL DETECTION & RECURRING SUBJECTS:
                   - Extract each unique class or activity with its exact start time and end time as shown in the timetable.
                   - Never duplicate, repeat, or split a single class period into multiple entries.
                   - Assign each class to the exact correct day and time slot without misplacing or shifting entries.
                   - If a cell is unclear, smudged, or unreadable, set "isAmbiguous": true and "confidence": 0.5 instead of guessing.
                
                3. TIME HANDLING:
                   - Extract actual start and end times in 12-hour AM/PM format (e.g., "9:00 AM", "10:00 AM", "1:00 PM").
                   - NEVER convert morning or midday classes into midnight times (e.g. 12:00 in daytime is 12:00 PM, never 12:00 AM; 1:00 to 5:00 in school hours is PM).
                   - Validate that the end time is chronologically later than the start time.
                   - Do NOT invent time slots or shift classes into adjacent rows.
                
                4. STRUCTURED JSON OUTPUT:
                Output strictly a JSON object with a "timetable" array with this exact schema:
                {
                  "timetable": [
                    {
                      "id": 1,
                      "dayOfWeek": "Monday",
                      "subject": "Mathematics",
                      "startTime": "9:00 AM",
                      "endTime": "10:00 AM",
                      "reminderLeadTime": 10,
                      "extractionConfidence": 0.98,
                      "isAmbiguous": false
                    }
                  ]
                }
            """.trimIndent()

            val jsonBody = JSONObject().apply {
                val contents = JSONArray().apply {
                    val contentObj = JSONObject().apply {
                        val parts = JSONArray().apply {
                            put(JSONObject().apply { put("text", prompt) })
                            put(JSONObject().apply {
                                val inlineData = JSONObject().apply {
                                    put("mimeType", "image/jpeg")
                                    put("data", base64Image)
                                }
                                put("inlineData", inlineData)
                            })
                        }
                        put("parts", parts)
                    }
                    put(contentObj)
                }
                put("contents", contents)

                val genConfig = JSONObject().apply {
                    put("responseMimeType", "application/json")
                    put("temperature", 0.0)
                }
                put("generationConfig", genConfig)
            }

            val request = Request.Builder()
                .url("$BASE_URL?key=$apiKey")
                .post(jsonBody.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            val response = httpClient.newCall(request).execute()
            val responseBody = response.body?.string() ?: ""

            if (!response.isSuccessful) {
                Log.e(TAG, "Gemini API error code: ${response.code}, body: $responseBody")
                if (ocrItems.isNotEmpty()) {
                    return@withContext ExtractionResult.Success(
                        items = ocrItems,
                        rawSummary = "Parsed ${ocrItems.size} items via OCR Scanner",
                        jsonObjectString = formatItemsToJson(ocrItems)
                    )
                }
                return@withContext ExtractionResult.Error("API request failed (${response.code}).")
            }

            val parsedItems = parseGeminiResponse(responseBody, defaultMinutesBefore)
                .filter { it.dayOfWeek in ALL_WEEKDAYS || it.dayOfWeek.equals("Unassigned", ignoreCase = true) }

            if (parsedItems.isEmpty()) {
                if (ocrItems.isNotEmpty()) {
                    return@withContext ExtractionResult.Success(
                        items = ocrItems,
                        rawSummary = "Detected ${ocrItems.size} items via OCR Scanner",
                        jsonObjectString = formatItemsToJson(ocrItems)
                    )
                }
                return@withContext ExtractionResult.Error("No timetable entries could be detected in this image.")
            }

            val formattedJson = formatItemsToJson(parsedItems)

            return@withContext ExtractionResult.Success(
                items = parsedItems,
                rawSummary = "Extracted ${parsedItems.size} timetable activities",
                jsonObjectString = formattedJson
            )

        } catch (e: Exception) {
            Log.e(TAG, "Extraction exception", e)
            if (ocrItems.isNotEmpty()) {
                return@withContext ExtractionResult.Success(
                    items = ocrItems,
                    rawSummary = "Extracted ${ocrItems.size} items via OCR",
                    jsonObjectString = formatItemsToJson(ocrItems)
                )
            }
            return@withContext ExtractionResult.Error("Scan failed: ${e.localizedMessage ?: "Unknown error"}")
        }
    }

    /**
     * Converts a list of ReminderItem to a JSON string with defined schema fields.
     */
    fun formatItemsToJson(items: List<ReminderItem>): String {
        val filtered = items.filter { it.dayOfWeek in ALL_WEEKDAYS }
        val jsonArray = JSONArray()
        for ((index, item) in filtered.withIndex()) {
            val obj = JSONObject().apply {
                put("id", if (item.id > 0) item.id else (index + 1).toLong())
                put("dayOfWeek", item.dayOfWeek)
                put("day", item.dayOfWeek)
                put("subject", item.title)
                put("startTime", item.startTime)
                put("endTime", item.endTime ?: "")
                put("reminderLeadTime", item.reminderMinutesBefore)
                put("reminderMinutesBefore", item.reminderMinutesBefore)
                put("extractionConfidence", item.extractionConfidence)
                put("confidence", item.extractionConfidence)
                put("isAmbiguous", item.isAmbiguous)
            }
            jsonArray.put(obj)
        }
        val root = JSONObject().apply {
            put("timetable", jsonArray)
        }
        return root.toString(2)
    }

    fun parseGeminiResponse(responseBody: String, defaultMinutesBefore: Int): List<ReminderItem> {
        val items = mutableListOf<ReminderItem>()
        try {
            val rootObj = JSONObject(responseBody)
            val candidates = rootObj.optJSONArray("candidates") ?: return emptyList()
            if (candidates.length() == 0) return emptyList()

            val candidate = candidates.getJSONObject(0)
            val content = candidate.optJSONObject("content") ?: return emptyList()
            val parts = content.optJSONArray("parts") ?: return emptyList()
            if (parts.length() == 0) return emptyList()

            var text = parts.getJSONObject(0).optString("text", "").trim()
            if (text.startsWith("```json")) {
                text = text.removePrefix("```json").trim()
            } else if (text.startsWith("```")) {
                text = text.removePrefix("```").trim()
            }
            if (text.endsWith("```")) {
                text = text.removeSuffix("```").trim()
            }

            val jsonArray = if (text.startsWith("[")) {
                JSONArray(text)
            } else if (text.startsWith("{")) {
                val jsonObject = JSONObject(text)
                jsonObject.optJSONArray("timetable")
                    ?: jsonObject.optJSONArray("schedule")
                    ?: jsonObject.optJSONArray("events")
                    ?: jsonObject.optJSONArray("items")
                    ?: jsonObject.optJSONArray("classes")
                    ?: JSONArray()
            } else {
                JSONArray()
            }

            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                val rawTitle = obj.optString("subject")
                    .ifBlank { obj.optString("activity") }
                    .ifBlank { obj.optString("title") }
                    .ifBlank { obj.optString("activityName") }
                    .ifBlank { obj.optString("className") }
                if (rawTitle.isBlank() || !isValidSubjectTitle(rawTitle)) continue

                val rawDate = obj.optString("date")
                val dayFromDate = if (rawDate.isNotBlank()) TimeUtils.getDayOfWeekFromDate(rawDate) else null
                val rawDay = obj.optString("dayOfWeek")
                    .ifBlank { obj.optString("day") }
                    .ifBlank { dayFromDate ?: "" }

                val isDayUnassigned = rawDay.isBlank() || rawDay.equals("Unassigned", ignoreCase = true)
                val expandedDays = if (isDayUnassigned) {
                    listOf("Unassigned")
                } else {
                    TimeUtils.expandDayRangeOrDays(rawDay)
                }

                val rawStartTime = obj.optString("startTime")
                    .ifBlank { obj.optString("time", "9:00 AM") }
                var rawEndTime = obj.optString("endTime").takeIf { it.isNotBlank() && it != "null" }

                var extractedStart = rawStartTime
                if ((rawStartTime.contains(" - ") || rawStartTime.contains(" to ", ignoreCase = true)) && rawEndTime.isNullOrBlank()) {
                    val partsRange = if (rawStartTime.contains(" - ")) {
                        rawStartTime.split(" - ")
                    } else {
                        rawStartTime.split(Pattern.compile(" to ", Pattern.CASE_INSENSITIVE))
                    }
                    if (partsRange.size >= 2) {
                        extractedStart = partsRange[0].trim()
                        rawEndTime = partsRange[1].trim()
                    }
                }

                val formattedStart = TimeUtils.formatTo12Hour(extractedStart)
                val formattedEnd = rawEndTime?.let { TimeUtils.formatTo12Hour(it) }

                val reminderLeadTime = obj.optInt("reminderLeadTime", obj.optInt("reminderMinutesBefore", defaultMinutesBefore))
                val confidence = obj.optDouble("extractionConfidence", obj.optDouble("confidence", 1.0)).toFloat()
                val isAmbiguous = obj.optBoolean("isAmbiguous", false) || confidence < 0.7f

                for (day in expandedDays) {
                    val finalDate = if (day in ALL_WEEKDAYS) {
                        if (rawDate.isNotBlank()) rawDate else TimeUtils.getIsoDateForDayOfWeek(day)
                    } else null

                    val itemConfidence = if (isDayUnassigned) 0.5f else confidence
                    val itemAmbiguous = isAmbiguous || isDayUnassigned

                    val splitItems = TimeUtils.splitAcrossTimeSlots(
                        title = rawTitle.trim(),
                        dayOfWeek = day,
                        startTime12 = formattedStart,
                        endTime12 = formattedEnd,
                        specificDate = finalDate,
                        defaultMinutesBefore = reminderLeadTime,
                        category = detectCategory(rawTitle),
                        confidence = itemConfidence,
                        isAmbiguous = itemAmbiguous
                    )
                    items.addAll(splitItems)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "JSON parsing error: ${e.message}", e)
        }

        val uniqueItems = items.distinctBy {
            "${it.dayOfWeek.lowercase()}_${it.startTime.lowercase()}_${it.title.lowercase()}"
        }

        return uniqueItems.sortedWith { a, b ->
            val dayComp = TimeUtils.getDayOrder(a.dayOfWeek).compareTo(TimeUtils.getDayOrder(b.dayOfWeek))
            if (dayComp != 0) dayComp else TimeUtils.compareTimes(a.startTime, b.startTime)
        }
    }

    private fun detectCategory(title: String): String {
        val lower = title.lowercase()
        return when {
            lower.contains("class") || lower.contains("lecture") || lower.contains("math") ||
                    lower.contains("physics") || lower.contains("chemistry") || lower.contains("biology") ||
                    lower.contains("computer") || lower.contains("data") || lower.contains("network") ||
                    lower.contains("operating") || lower.contains("lab") || lower.contains("seminar") ||
                    lower.contains("study") -> "Class"
            lower.contains("gym") || lower.contains("workout") || lower.contains("fitness") -> "Fitness"
            lower.contains("meeting") || lower.contains("sync") || lower.contains("standup") -> "Meeting"
            else -> "General"
        }
    }

    /**
     * Preprocesses blurry or low-contrast physical timetable images by:
     * 1. Rescaling to optimal dimension if too large or too small
     * 2. Boosting contrast and mild sharpening simulation for clearer OCR
     */
    private fun preprocessBlurryImage(src: Bitmap): Bitmap {
        return try {
            val maxDim = 1600
            val width = src.width
            val height = src.height

            val scale = if (width > maxDim || height > maxDim) {
                maxDim.toFloat() / maxOf(width, height)
            } else if (width < 600 && height < 600) {
                2.0f
            } else {
                1.0f
            }

            val targetW = (width * scale).toInt().coerceAtLeast(1)
            val targetH = (height * scale).toInt().coerceAtLeast(1)

            val output = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(output)

            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

            // High contrast matrix (boost text edges against background)
            val cm = ColorMatrix().apply {
                set(
                    floatArrayOf(
                        1.25f, 0f, 0f, 0f, -25f,
                        0f, 1.25f, 0f, 0f, -25f,
                        0f, 0f, 1.25f, 0f, -25f,
                        0f, 0f, 0f, 1.0f, 0f
                    )
                )
            }
            paint.colorFilter = ColorMatrixColorFilter(cm)

            val srcRect = android.graphics.Rect(0, 0, width, height)
            val dstRect = android.graphics.Rect(0, 0, targetW, targetH)
            canvas.drawBitmap(src, srcRect, dstRect, paint)

            output
        } catch (e: Exception) {
            Log.w(TAG, "Image preprocessing fallback: ${e.message}")
            src
        }
    }

    private fun isValidSubjectTitle(title: String): Boolean {
        val trimmed = title.trim()
        if (trimmed.length < 2) return false
        val lower = trimmed.lowercase(java.util.Locale.US)
        if (lower in listOf(
                "day", "time", "day/time", "day/", "day / time", "time/day", "period", "periods", "slot", "slots",
                "am", "pm", "mon", "tue", "wed", "thu", "fri", "sat", "sun",
                "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
                "room", "schedule", "matrix", "subject", "subjects", "hour", "hours", "lunch", "break"
            )
        ) return false
        if (lower.contains("day/time") || lower.contains("day / time") || lower.contains("time / day")) return false
        if (lower.startsWith("room ") || lower.startsWith("lh-") || lower.startsWith("hall ")) return false
        if (trimmed.matches(Regex("^[0-9\\W_]+$"))) return false

        if (trimmed.matches(Regex(".*\\d{1,2}[:.]\\d{2}.*", RegexOption.IGNORE_CASE)) &&
            (lower.contains("-") || lower.contains("to") || lower.contains("–") || lower.contains("am") || lower.contains("pm"))) {
            if (!lower.contains("lab") && !lower.contains("class") && !lower.contains("session") && !lower.contains("lecture") && !lower.contains("practical")) {
                return false
            }
        }
        return true
    }

    private fun bitmapToBase64(bitmap: Bitmap): String {
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, stream)
        val byteArray = stream.toByteArray()
        return Base64.encodeToString(byteArray, Base64.NO_WRAP)
    }
}
