package com.example.data

import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale

/** Pure validation helpers for untrusted model output. */
object AiResponseValidation {
    private val receiptCategories = setOf(
        "Digital Subscription",
        "Physical Warranty",
        "Proof of Payment"
    )

    fun cleanJsonResponse(rawText: String): String {
        var text = rawText.trim()
        text = when {
            text.startsWith("```json", ignoreCase = true) -> text.substringAfter('\n', "")
            text.startsWith("```") -> text.substringAfter('\n', "")
            else -> text
        }.trim()
        if (text.endsWith("```")) text = text.removeSuffix("```").trim()
        require(text.startsWith("{") && text.endsWith("}")) { "AI response was not a JSON object." }
        return text
    }

    fun parseStrictDate(value: String, pattern: String): Long? {
        val regex = when (pattern) {
            "yyyy-MM-dd" -> Regex("""\d{4}-\d{2}-\d{2}""")
            "yyyy-MM-dd HH:mm:ss" -> Regex("""\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}""")
            else -> return null
        }
        if (!regex.matches(value)) return null
        val format = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
        val position = ParsePosition(0)
        val parsed = format.parse(value, position) ?: return null
        return if (position.index == value.length) parsed.time else null
    }

    fun validateReceipt(
        merchantName: String,
        amount: String,
        purchaseDate: String,
        category: String,
        expiryOrRenewalDate: String
    ) {
        require(merchantName.isNotBlank()) { "AI response did not include a merchant name." }
        require(amount.isNotBlank() && amount.any(Char::isDigit)) {
            "AI response did not include a valid amount."
        }
        val purchase = parseStrictDate(purchaseDate, "yyyy-MM-dd")
            ?: throw IllegalArgumentException("AI response included an invalid purchase date.")
        val expiry = parseStrictDate(expiryOrRenewalDate, "yyyy-MM-dd")
            ?: throw IllegalArgumentException("AI response included an invalid expiry/renewal date.")
        require(expiry >= purchase) { "AI response expiry date is before the purchase date." }
        require(category in receiptCategories) { "AI response included an unsupported category." }
    }

    fun validateReminder(
        title: String,
        targetLocalTime: String,
        actionType: String,
        deepLinkUrl: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        require(title.isNotBlank()) { "AI response did not include a reminder title." }
        val target = parseStrictDate(targetLocalTime, "yyyy-MM-dd HH:mm:ss")
            ?: throw IllegalArgumentException("AI response included an invalid reminder time.")
        require(target > nowMillis) { "AI reminder time is in the past. Please try a future time." }
        require(actionType in setOf("DeepLink", "OpenApp", "SimpleAlert")) {
            "AI response included an unsupported reminder action."
        }
        if (deepLinkUrl.isNotBlank()) {
            require(deepLinkUrl.startsWith("https://")) {
                "AI response included a non-HTTPS reminder link."
            }
        }
    }
}
