package com.example.data

import android.content.Context
import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PreferencesManager(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("snapvault_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_IS_PREMIUM = "isPremiumUser"
        private const val KEY_LAST_AD_WATCHED = "lastAdWatchedDate"
    }

    var isPremiumUser: Boolean
        get() = prefs.getBoolean(KEY_IS_PREMIUM, false)
        set(value) = prefs.edit().putBoolean(KEY_IS_PREMIUM, value).apply()

    var lastAdWatchedDate: String
        get() = prefs.getString(KEY_LAST_AD_WATCHED, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LAST_AD_WATCHED, value).apply()

    var aiRemindersJson: String
        get() = prefs.getString("ai_reminders_list", "[]") ?: "[]"
        set(value) = prefs.edit().putString("ai_reminders_list", value).apply()

    // Helper to check if user has access key to Gemini OCR Scanner.
    // User gets access if:
    // 1) They are a Premium Lifetime User, OR
    // 2) They successfully watched a simulated video ad today (current local calendar date = lastAdWatchedDate)
    fun hasScannerAccess(): Boolean {
        if (isPremiumUser) return true
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        return lastAdWatchedDate == todayStr
    }

    fun recordAdWatchedToday() {
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        lastAdWatchedDate = todayStr
    }

    fun revokeAdWatched() {
        lastAdWatchedDate = ""
    }
}
