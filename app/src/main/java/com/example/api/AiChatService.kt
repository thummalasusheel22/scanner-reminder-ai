package com.example.api

import android.util.Log
import com.example.BuildConfig
import com.example.model.ChatMessage
import com.example.model.ReminderItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object AiChatService {

    private const val TAG = "AiChatService"
    private const val MODEL_NAME = "gemini-3.5-flash"
    private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models/$MODEL_NAME:generateContent"

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(60, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    suspend fun sendMessage(
        userMessage: String,
        conversationHistory: List<ChatMessage>,
        timetableItems: List<ReminderItem>
    ): Result<String> = withContext(Dispatchers.IO) {
        val apiKey = BuildConfig.GEMINI_API_KEY
        if (apiKey.isBlank() || apiKey == "MY_GEMINI_API_KEY") {
            // Intelligent local assistant response if API key is not yet set
            val localReply = generateLocalSmartReply(userMessage, timetableItems)
            return@withContext Result.success(localReply)
        }

        try {
            val systemInstructionText = buildSystemInstruction(timetableItems)

            val contentsArray = JSONArray()

            // Include last 10 messages for context
            val recentHistory = conversationHistory.takeLast(10)
            for (msg in recentHistory) {
                val role = if (msg.isUser) "user" else "model"
                val contentObj = JSONObject().apply {
                    put("role", role)
                    val parts = JSONArray().apply {
                        put(JSONObject().apply { put("text", msg.text) })
                    }
                    put("parts", parts)
                }
                contentsArray.put(contentObj)
            }

            // Append current user message
            contentsArray.put(JSONObject().apply {
                put("role", "user")
                val parts = JSONArray().apply {
                    put(JSONObject().apply { put("text", userMessage) })
                }
                put("parts", parts)
            })

            val jsonBody = JSONObject().apply {
                put("contents", contentsArray)

                val systemInstructionObj = JSONObject().apply {
                    val parts = JSONArray().apply {
                        put(JSONObject().apply { put("text", systemInstructionText) })
                    }
                    put("parts", parts)
                }
                put("systemInstruction", systemInstructionObj)

                val genConfig = JSONObject().apply {
                    put("temperature", 0.7)
                    put("topP", 0.95)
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
                Log.e(TAG, "Gemini API Chat Error: ${response.code} -> $responseBody")
                val localReply = generateLocalSmartReply(userMessage, timetableItems)
                return@withContext Result.success(localReply)
            }

            val rootObj = JSONObject(responseBody)
            val candidates = rootObj.optJSONArray("candidates")
            if (candidates != null && candidates.length() > 0) {
                val candidate = candidates.getJSONObject(0)
                val content = candidate.optJSONObject("content")
                val parts = content?.optJSONArray("parts")
                val replyText = parts?.optJSONObject(0)?.optString("text")
                if (!replyText.isNullOrBlank()) {
                    return@withContext Result.success(replyText.trim())
                }
            }

            val fallback = generateLocalSmartReply(userMessage, timetableItems)
            Result.success(fallback)
        } catch (e: Exception) {
            Log.e(TAG, "Exception during AI chat", e)
            val localFallback = generateLocalSmartReply(userMessage, timetableItems)
            Result.success(localFallback)
        }
    }

    private fun buildSystemInstruction(timetableItems: List<ReminderItem>): String {
        val scheduleSummary = if (timetableItems.isEmpty()) {
            "No timetable items have been scanned or added yet."
        } else {
            timetableItems.groupBy { it.dayOfWeek }.entries.joinToString("\n") { (day, items) ->
                val list = items.joinToString("; ") { "${it.title} (${it.startTime} - ${it.endTime ?: "N/A"}) [Category: ${it.category}, Alert: ${it.reminderMinutesBefore}m before]" }
                "- $day: $list"
            }
        }

        return """
            You are ScanReminder AI, an intelligent, helpful, and friendly academic & schedule companion.
            You can answer questions about the user's schedule, advise on time management, explain app features, or answer ANY question the user asks (study tips, homework help, productivity, general knowledge, etc.).
            
            Current User Timetable Schedule:
            $scheduleSummary
            
            Guidelines:
            - Keep responses clear, warm, structured, and easy to read on mobile.
            - If the user asks about their timetable, check their schedule above and provide specific times and subjects.
            - If they ask for productivity or study advice, give concise, actionable tips.
            - Feel free to use clean markdown formatting (bullet points, bold text).
        """.trimIndent()
    }

    private fun generateLocalSmartReply(query: String, timetableItems: List<ReminderItem>): String {
        val q = query.lowercase()
        return when {
            q.contains("today") || q.contains("schedule today") -> {
                val today = com.example.util.TimeUtils.getTodayDayName()
                val items = timetableItems.filter { it.dayOfWeek.equals(today, ignoreCase = true) || it.dayOfWeek.equals("Daily", ignoreCase = true) }
                if (items.isEmpty()) {
                    "You have no scheduled classes or reminders for today ($today)! 🎉 Enjoy your free time or use it for study."
                } else {
                    val list = items.joinToString("\n") { "• **${it.title}**: ${it.startTime} - ${it.endTime ?: "End"} (${it.category})" }
                    "Here is your schedule for **$today**:\n\n$list\n\nAll notifications will alert you ahead of time!"
                }
            }
            q.contains("tomorrow") -> {
                val days = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
                val today = com.example.util.TimeUtils.getTodayDayName()
                val tomorrowIdx = (days.indexOf(today) + 1) % 7
                val tomorrow = days[tomorrowIdx]
                val items = timetableItems.filter { it.dayOfWeek.equals(tomorrow, ignoreCase = true) || it.dayOfWeek.equals("Daily", ignoreCase = true) }
                if (items.isEmpty()) {
                    "No classes scheduled for tomorrow (**$tomorrow**)."
                } else {
                    val list = items.joinToString("\n") { "• **${it.title}**: ${it.startTime} - ${it.endTime ?: "End"}" }
                    "Schedule for **$tomorrow**:\n\n$list"
                }
            }
            q.contains("how to scan") || q.contains("how do i scan") -> {
                "To scan your timetable:\n1. Tap the **Scan** icon in the bottom navigation.\n2. Take a clear photo of your timetable or choose an image from your gallery.\n3. The AI and ML Kit scanner will automatically extract every subject, day, and time slot.\n4. Review and confirm to save all reminders!"
            }
            q.contains("summary") || q.contains("classes") || q.contains("all schedule") -> {
                if (timetableItems.isEmpty()) {
                    "You don't have any classes in your timetable yet. Tap the **Scan** tab to upload or snap a picture of your schedule!"
                } else {
                    "You have **${timetableItems.size} total scheduled items** across the week. You can view the full weekly grid matrix in the **Timetable** tab."
                }
            }
            q.contains("tip") || q.contains("study") -> {
                "Here are 3 quick study tips:\n\n1. **Pomodoro Technique**: Study for 25 minutes, then take a 5-minute break.\n2. **Active Recall**: Test yourself with flashcards rather than re-reading notes.\n3. **Prep the Night Before**: Check your ScanReminder timetable before bed so you know exactly what books and materials to pack!"
            }
            else -> {
                "I'm your **ScanReminder AI Assistant**! I can help you with:\n\n• Checking today's or tomorrow's class schedule\n• Finding study gaps and free hours\n• Tips for studying, productivity, or exam prep\n• App guidance and timetable scanning help\n\nAsk me anything!"
            }
        }
    }
}
