package com.example.data

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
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

object GeminiScanner {
    private const val TAG = "GeminiScanner"
    private const val MODEL_NAME = "gemini-3.5-flash"
    private const val API_URL = "https://generativelanguage.googleapis.com/v1beta/models/$MODEL_NAME:generateContent"

    private val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    /**
     * Converts a Bitmap to a JPEG Base64 string.
     */
    fun Bitmap.toBase64(): String {
        val outputStream = ByteArrayOutputStream()
        this.compress(Bitmap.CompressFormat.JPEG, 75, outputStream)
        val byteArray = outputStream.toByteArray()
        return Base64.encodeToString(byteArray, Base64.NO_WRAP)
    }

    /**
     * Scans an image Base64 payload and parses receipt details using raw Gemini REST API.
     */
    suspend fun scanReceipt(imageBase64: String): String = withContext(Dispatchers.IO) {
        val apiKey = BuildConfig.GEMINI_API_KEY
        if (apiKey.isEmpty() || apiKey == "MY_GEMINI_API_KEY") {
            Log.e(TAG, "Gemini API key is not configured inside .env / Secrets")
            return@withContext createMockFallbackResponse("No API key configured inside Secrets.")
        }

        val prompt = """
            You are a specialized receipt scanner engine. Analyze the attached payment screenshot or scanned physical receipt.
            Extract structural transaction details and output them in a SINGLE, strictly valid JSON object.
            Do not wrap the JSON output block inside markdown backticks (```json ... ```). Output raw JSON.
            The schema must format exactly as follows:
            {
              "merchant_name": "String (e.g., Star Tech, YouTube Premium)",
              "amount": "String containing formatted currency (e.g., 1500 BDT, $11.99)",
              "purchase_date": "YYYY-MM-DD",
              "category": "Digital Subscription / Physical Warranty / Proof of Payment",
              "expiry_or_renewal_date": "YYYY-MM-DD (Calculated automatically by parsing context or adding terms like 30 days or 1 year directly to the purchase_date)",
              "metadata": "String (Extract serial numbers, transaction IDs, support contacts, or subscription keys if visible, else empty string)"
            }
        """.trimIndent()

        // Build request body manually using JSONObject for maximum reliability
        try {
            val requestJson = JSONObject()
            
            // contents array
            val contentsArray = JSONArray()
            val contentObj = JSONObject()
            val partsArray = JSONArray()
            
            // Text part
            val textPart = JSONObject().put("text", prompt)
            partsArray.put(textPart)
            
            // Image part
            val imagePart = JSONObject().put("inlineData", JSONObject()
                .put("mimeType", "image/jpeg")
                .put("data", imageBase64)
            )
            partsArray.put(imagePart)
            
            contentObj.put("parts", partsArray)
            contentsArray.put(contentObj)
            requestJson.put("contents", contentsArray)

            // Configuration for JSON formatting
            val generationConfig = JSONObject()
            generationConfig.put("responseMimeType", "application/json")
            requestJson.put("generationConfig", generationConfig)

            val mediaType = "application/json; charset=utf-8".toMediaType()
            val requestBody = requestJson.toString().toRequestBody(mediaType)

            val request = Request.Builder()
                .url("$API_URL?key=$apiKey")
                .post(requestBody)
                .build()

            client.newCall(request).execute().use { response ->
                val bodyString = response.body?.string() ?: ""
                Log.d(TAG, "Gemini API Response: $bodyString")

                if (!response.isSuccessful) {
                    Log.e(TAG, "API call failed with code ${response.code}: $bodyString")
                    return@withContext createMockFallbackResponse("API HTTP error ${response.code}")
                }

                // Extract textual response
                val mainJson = JSONObject(bodyString)
                val candidates = mainJson.optJSONArray("candidates")
                if (candidates != null && candidates.length() > 0) {
                    val content = candidates.getJSONObject(0).optJSONObject("content")
                    val parts = content?.optJSONArray("parts")
                    if (parts != null && parts.length() > 0) {
                        val textResult = parts.getJSONObject(0).optString("text", "")
                        return@withContext cleanJsonResponse(textResult)
                    }
                }
                return@withContext createMockFallbackResponse("Invalid API response format")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception during receipt scanning: ${e.message}", e)
            return@withContext createMockFallbackResponse(e.localizedMessage ?: "Scanning failed")
        }
    }

    /**
     * Cleans Gemini text, stripping potential triple-backticks if returning markdown format.
     */
    private fun cleanJsonResponse(rawText: String): String {
        var text = rawText.trim()
        if (text.startsWith("```json")) {
            text = text.substringAfter("```json")
        } else if (text.startsWith("```")) {
            text = text.substringAfter("```")
        }
        if (text.endsWith("```")) {
            text = text.substringBeforeLast("```")
        }
        return text.trim()
    }

    /**
     * Helper to return a cleanly formatted fallback mock when API Key fails.
     */
    private fun createMockFallbackResponse(errorMessage: String): String {
        val root = JSONObject()
        root.put("merchant_name", "Mock Demo Bank / Google")
        root.put("amount", "$9.99 USD")
        root.put("purchase_date", "2026-05-29")
        root.put("category", "Digital Subscription")
        root.put("expiry_or_renewal_date", "2026-06-29")
        root.put("metadata", "Transaction ID: TXN_DEMO_99881. Ex: $errorMessage")
        return root.toString()
    }

    /**
     * Parses a voice transcript or text user command to output scheduled AI reminder metadata.
     */
    suspend fun parseSmartReminder(transcript: String, userTimezone: String, currentDeviceTime: String): String = withContext(Dispatchers.IO) {
        val apiKey = BuildConfig.GEMINI_API_KEY
        if (apiKey.isEmpty() || apiKey == "MY_GEMINI_API_KEY") {
            Log.e(TAG, "Gemini API key is not configured inside .env or Secrets Panel")
            return@withContext createMockReminderFallback(transcript, currentDeviceTime)
        }

        val prompt = """
            You are a smart AI scheduling assistant for "VocaMind AI". Your task is to process the user's voice transcript or text input regarding reminders, events, global broadcasts, or subscriptions.
            
            Inputs:
            - User Transcript: "$transcript"
            - User Device Local Timezone: "$userTimezone"
            - Current Reference Device Time: "$currentDeviceTime"
            
            Instructions:
            1. Parse the event/subscription details from the transcript.
            2. Identify any relevant scheduling rules, times, or dates.
            3. Convert standard fixture or broadcast times to the user's local operating system timezone ($userTimezone) using the reference current time: "$currentDeviceTime".
            4. Automatically pair the event with its exact match system link. For sports/streams (like YouTube channel "CazeTV" or "Cristiano Ronaldo YouTube stream"), identify "YouTube" and match with its direct url, e.g. "https://www.youtube.com/@CazeTV". For online streams/shows, use the respective direct web URLs.
            5. Return a SINGLE, strictly valid JSON object without markdown formatting backticks (do not output ```json).
            
            The JSON schema must format EXACTLY like this:
            {
              "reminder_title": "String (e.g., FIFA World Cup Match on CazéTV)",
              "event_description": "String detailing the exact contextual parsed information like teams, stream source, etc.",
              "target_local_time": "YYYY-MM-DD HH:MM:SS (Calculated dynamically to match the user's local device timezone)",
              "action_type": "DeepLink",
              "deep_link_url": "String (e.g., 'https://www.youtube.com/@CazeTV')",
              "notification_payload": {
                "body": "String (The push notifications body message, alert to show in the phone tray)",
                "button_label": "String (The label for action drawer buttons, e.g., 'Watch Live on YouTube')"
              }
            }
        """.trimIndent()

        try {
            val requestJson = JSONObject()
            val contentsArray = JSONArray()
            val contentObj = JSONObject()
            val partsArray = JSONArray()
            
            val textPart = JSONObject().put("text", prompt)
            partsArray.put(textPart)
            
            contentObj.put("parts", partsArray)
            contentsArray.put(contentObj)
            requestJson.put("contents", contentsArray)

            val generationConfig = JSONObject()
            generationConfig.put("responseMimeType", "application/json")
            requestJson.put("generationConfig", generationConfig)

            val mediaType = "application/json; charset=utf-8".toMediaType()
            val requestBody = requestJson.toString().toRequestBody(mediaType)

            val request = Request.Builder()
                .url("$API_URL?key=$apiKey")
                .post(requestBody)
                .build()

            client.newCall(request).execute().use { response ->
                val bodyString = response.body?.string() ?: ""
                Log.d(TAG, "Gemini API Smart Reminder Response: $bodyString")

                if (!response.isSuccessful) {
                    Log.e(TAG, "API call failed with code ${response.code}: $bodyString")
                    return@withContext createMockReminderFallback(transcript, currentDeviceTime)
                }

                val mainJson = JSONObject(bodyString)
                val candidates = mainJson.optJSONArray("candidates")
                if (candidates != null && candidates.length() > 0) {
                    val content = candidates.getJSONObject(0).optJSONObject("content")
                    val parts = content?.optJSONArray("parts")
                    if (parts != null && parts.length() > 0) {
                        val textResult = parts.getJSONObject(0).optString("text", "")
                        return@withContext cleanJsonResponse(textResult)
                    }
                }
                return@withContext createMockReminderFallback(transcript, currentDeviceTime)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception during smart reminder parsing: ${e.message}", e)
            return@withContext createMockReminderFallback(transcript, currentDeviceTime)
        }
    }

    private fun createMockReminderFallback(transcript: String, currentDeviceTime: String): String {
        val root = JSONObject()
        val lower = transcript.lowercase()
        val cazeTvUrl = "https://www.youtube.com/@CazeTV"
        
        if (lower.contains("caze") || lower.contains("fifa") || lower.contains("world cup")) {
            root.put("reminder_title", "FIFA World Cup 2026: Match Streaming")
            root.put("event_description", "Live event broadcast on CazéTV channel backed by Cristiano Ronaldo.")
            root.put("target_local_time", currentDeviceTime) // Demo instantly!
            root.put("action_type", "DeepLink")
            root.put("deep_link_url", cazeTvUrl)
            
            val payload = JSONObject()
            payload.put("body", "CR7 streams are LIVE! Turn on CazéTV now to watch FIFA World Cup matches on YouTube.")
            payload.put("button_label", "Watch Live on YouTube")
            root.put("notification_payload", payload)
        } else {
            root.put("reminder_title", "Smart Reminder Activity")
            root.put("event_description", "Automatic extracted alert from text: '$transcript'")
            root.put("target_local_time", currentDeviceTime)
            root.put("action_type", "SimpleAlert")
            root.put("deep_link_url", "https://www.google.com")
            
            val payload = JSONObject()
            payload.put("body", "Smart reminder details trigger event: $transcript")
            payload.put("button_label", "Open Browser Link")
            root.put("notification_payload", payload)
        }
        return root.toString()
    }
}
