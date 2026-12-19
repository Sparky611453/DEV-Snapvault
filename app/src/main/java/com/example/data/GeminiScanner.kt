package com.example.data

import android.graphics.Bitmap
import android.util.Base64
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

class GeminiException(message: String, cause: Throwable? = null) : Exception(message, cause)

object GeminiScanner {
    private const val MODEL_NAME = "gemini-3.5-flash"
    private const val API_URL = "https://generativelanguage.googleapis.com/v1beta/models/$MODEL_NAME:generateContent"

    /**
     * Builds the request target without ever logging credentials or payloads.
     *
     * Production builds must set GEMINI_PROXY_URL to an HTTPS backend endpoint that
     * owns the Gemini credential and returns the Gemini generateContent response.
     * Direct GEMINI_API_KEY use is intentionally debug-only because a key embedded
     * in an APK can be extracted.
     */
    private fun requestBuilder(): Request.Builder {
        val proxyUrl = BuildConfig.GEMINI_PROXY_URL.trim()
        if (proxyUrl.isNotEmpty()) {
            require(proxyUrl.startsWith("https://")) { "GEMINI_PROXY_URL must use HTTPS." }
            return Request.Builder().url(proxyUrl)
        }
        if (!BuildConfig.DEBUG) {
            throw GeminiException(
                "AI service is not configured for this release. A backend proxy is required."
            )
        }
        val apiKey = BuildConfig.GEMINI_API_KEY.trim()
        if (apiKey.isEmpty() || apiKey == "MY_GEMINI_API_KEY") {
            throw GeminiException("Gemini is not configured. Set GEMINI_PROXY_URL or a debug GEMINI_API_KEY.")
        }
        return Request.Builder().url(API_URL).header("x-goog-api-key", apiKey)
    }

    private fun executeForJson(requestJson: JSONObject): String {
        val requestBody = requestJson.toString()
            .toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = requestBuilder().post(requestBody).build()
        try {
            client.newCall(request).execute().use { response ->
                val bodyString = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    // Do not log the response body: it may contain user/model content.
                    throw GeminiException("AI service request failed (HTTP ${response.code}). Please retry.")
                }
                val candidates = JSONObject(bodyString).optJSONArray("candidates")
                val text = candidates
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optString("text")
                    .orEmpty()
                if (text.isBlank()) throw GeminiException("AI service returned an empty response.")
                return AiResponseValidation.cleanJsonResponse(text)
            }
        } catch (e: GeminiException) {
            throw e
        } catch (e: IllegalArgumentException) {
            throw GeminiException(e.message ?: "AI response could not be validated.", e)
        } catch (e: Exception) {
            throw GeminiException("Could not reach the AI service. Check the connection and retry.", e)
        }
    }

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
        require(imageBase64.isNotBlank()) { "No receipt image was provided." }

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

        executeForJson(requestJson)
    }

    /**
     * Parses a voice transcript or text user command to output scheduled AI reminder metadata.
     */
    suspend fun parseSmartReminder(transcript: String, userTimezone: String, currentDeviceTime: String): String = withContext(Dispatchers.IO) {
        require(transcript.isNotBlank()) { "Reminder text was empty." }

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

        executeForJson(requestJson)
    }

}
