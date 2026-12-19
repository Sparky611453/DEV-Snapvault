package com.example.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.*
import com.example.data.GeminiScanner.toBase64
import com.example.BuildConfig
import com.example.utils.AlarmScheduler
import com.example.utils.ExportHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

class ReceiptViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getDatabase(application)
    private val receiptDao = db.receiptDao()
    private val prefs = PreferencesManager(application)

    // State Variables
    private val _allReceipts = MutableStateFlow<List<Receipt>>(emptyList())
    val allReceipts: StateFlow<List<Receipt>> = _allReceipts.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _isShowingAd = MutableStateFlow(false)
    val isShowingAd: StateFlow<Boolean> = _isShowingAd.asStateFlow()

    private val _isPremium = MutableStateFlow(BuildConfig.DEBUG && prefs.isPremiumUser)
    val isPremium: StateFlow<Boolean> = _isPremium.asStateFlow()

    private val _lastAdWatched = MutableStateFlow(prefs.lastAdWatchedDate)
    val lastAdWatched: StateFlow<String> = _lastAdWatched.asStateFlow()

    private val _aiReminders = MutableStateFlow<List<AIReminder>>(emptyList())
    val aiReminders: StateFlow<List<AIReminder>> = _aiReminders.asStateFlow()

    private val _isAnalyzingReminder = MutableStateFlow(false)
    val isAnalyzingReminder: StateFlow<Boolean> = _isAnalyzingReminder.asStateFlow()

    init {
        // Collect database updates
        viewModelScope.launch {
            receiptDao.getAllReceipts().collect { receipts ->
                _allReceipts.value = receipts
            }
        }
        loadAIReminders()
    }

    private fun loadAIReminders() {
        val jsonStr = prefs.aiRemindersJson
        val list = mutableListOf<AIReminder>()
        try {
            val array = org.json.JSONArray(jsonStr)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    AIReminder(
                        id = obj.getString("id"),
                        title = obj.getString("title"),
                        description = obj.getString("description"),
                        targetLocalTime = obj.getString("targetLocalTime"),
                        actionType = obj.getString("actionType"),
                        deepLinkUrl = obj.getString("deepLinkUrl"),
                        body = obj.getString("body"),
                        buttonLabel = obj.getString("buttonLabel"),
                        isTriggered = obj.optBoolean("isTriggered", false),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
        } catch (_: Exception) {
            // Corrupt local reminder JSON should not crash startup or leak contents to logs.
        }
        _aiReminders.value = list.sortedByDescending { it.createdAt }
    }

    private fun saveAIRemindersList(list: List<AIReminder>) {
        val array = org.json.JSONArray()
        for (item in list) {
            val obj = JSONObject()
            obj.put("id", item.id)
            obj.put("title", item.title)
            obj.put("description", item.description)
            obj.put("targetLocalTime", item.targetLocalTime)
            obj.put("actionType", item.actionType)
            obj.put("deepLinkUrl", item.deepLinkUrl)
            obj.put("body", item.body)
            obj.put("buttonLabel", item.buttonLabel)
            obj.put("isTriggered", item.isTriggered)
            obj.put("createdAt", item.createdAt)
            array.put(obj)
        }
        prefs.aiRemindersJson = array.toString()
        _aiReminders.value = list.sortedByDescending { it.createdAt }
    }

    fun parseAndSaveSmartReminder(transcript: String, onComplete: (Boolean) -> Unit) {
        val context = getApplication<Application>()
        if (!hasScannerAccess()) {
            Toast.makeText(context, "Premium / Ad Token required to invoke AI scheduling math!", Toast.LENGTH_LONG).show()
            onComplete(false)
            return
        }

        viewModelScope.launch {
            _isAnalyzingReminder.value = true
            try {
                val timezone = TimeZone.getDefault().id
                val currentLocalTime = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                
                val jsonString = GeminiScanner.parseSmartReminder(transcript, timezone, currentLocalTime)
                val json = JSONObject(jsonString)
                
                val title = json.optString("reminder_title").trim()
                val description = json.optString("event_description").trim()
                val targetLocalTime = json.optString("target_local_time").trim()
                val actionType = json.optString("action_type", "SimpleAlert").trim()
                val deepLinkUrl = json.optString("deep_link_url").trim()
                AiResponseValidation.validateReminder(title, targetLocalTime, actionType, deepLinkUrl)

                val notificationPayload = json.optJSONObject("notification_payload")
                val body = notificationPayload?.optString("body")?.trim().orEmpty()
                    .ifBlank { description.ifBlank { title } }
                val buttonLabel = notificationPayload?.optString("button_label")?.trim().orEmpty()
                    .ifBlank { "Open" }
                
                val reminder = AIReminder(
                    id = UUID.randomUUID().toString().take(8),
                    title = title,
                    description = description,
                    targetLocalTime = targetLocalTime,
                    actionType = actionType,
                    deepLinkUrl = deepLinkUrl,
                    body = body,
                    buttonLabel = buttonLabel
                )

                val updatedList = _aiReminders.value.toMutableList()
                updatedList.add(reminder)
                saveAIRemindersList(updatedList)

                if (!scheduleAIReminderAlarm(reminder)) {
                    saveAIRemindersList(_aiReminders.value.filterNot { it.id == reminder.id })
                    throw IllegalStateException("Reminder time could not be scheduled.")
                }
                onComplete(true)
            } catch (e: Exception) {
                Log.e("ReceiptViewModel", "Failed to parse smart reminder")
                Toast.makeText(context, e.localizedMessage ?: "Failed to analyze voice command.", Toast.LENGTH_LONG).show()
                onComplete(false)
            } finally {
                _isAnalyzingReminder.value = false
            }
        }
    }

    fun parseSmartReminderIntent(transcript: String, onResult: (AIReminder?) -> Unit) {
        val context = getApplication<Application>()
        if (!hasScannerAccess()) {
            Toast.makeText(context, "Premium / Ad Token required to invoke AI scheduling math!", Toast.LENGTH_LONG).show()
            onResult(null)
            return
        }

        viewModelScope.launch {
            _isAnalyzingReminder.value = true
            try {
                val timezone = TimeZone.getDefault().id
                val currentLocalTime = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                
                val jsonString = GeminiScanner.parseSmartReminder(transcript, timezone, currentLocalTime)
                val json = JSONObject(jsonString)
                
                val title = json.optString("reminder_title").trim()
                val description = json.optString("event_description").trim()
                val targetLocalTime = json.optString("target_local_time").trim()
                val actionType = json.optString("action_type", "SimpleAlert").trim()
                val deepLinkUrl = json.optString("deep_link_url").trim()
                AiResponseValidation.validateReminder(title, targetLocalTime, actionType, deepLinkUrl)

                val notificationPayload = json.optJSONObject("notification_payload")
                val body = notificationPayload?.optString("body")?.trim().orEmpty()
                    .ifBlank { description.ifBlank { title } }
                val buttonLabel = notificationPayload?.optString("button_label")?.trim().orEmpty()
                    .ifBlank { "Open" }
                
                val reminder = AIReminder(
                    id = UUID.randomUUID().toString().take(8),
                    title = title,
                    description = description,
                    targetLocalTime = targetLocalTime,
                    actionType = actionType,
                    deepLinkUrl = deepLinkUrl,
                    body = body,
                    buttonLabel = buttonLabel
                )
                onResult(reminder)
            } catch (e: Exception) {
                Log.e("ReceiptViewModel", "Failed to parse smart reminder intent")
                onResult(null)
            } finally {
                _isAnalyzingReminder.value = false
            }
        }
    }

    fun commitAndScheduleAIReminder(reminder: AIReminder) {
        val context = getApplication<Application>()
        try {
            AiResponseValidation.validateReminder(
                reminder.title,
                reminder.targetLocalTime,
                reminder.actionType,
                reminder.deepLinkUrl
            )
        } catch (e: IllegalArgumentException) {
            Toast.makeText(context, e.message ?: "Invalid reminder.", Toast.LENGTH_LONG).show()
            return
        }
        val updatedList = _aiReminders.value.toMutableList()
        updatedList.add(reminder)
        saveAIRemindersList(updatedList)
        if (scheduleAIReminderAlarm(reminder)) {
            Toast.makeText(context, "Successfully Scheduled: ${reminder.title}", Toast.LENGTH_SHORT).show()
        } else {
            saveAIRemindersList(_aiReminders.value.filterNot { it.id == reminder.id })
            Toast.makeText(context, "Reminder could not be scheduled.", Toast.LENGTH_LONG).show()
        }
    }

    fun scheduleAIReminderAlarm(reminder: AIReminder, immediately: Boolean = false): Boolean {
        val context = getApplication<Application>()
        if (immediately && !BuildConfig.DEBUG) return false
        if (immediately) {
            val testReminder = reminder.copy(
                targetLocalTime = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                    .format(Date(System.currentTimeMillis() + 5_000))
            )
            return AlarmScheduler.scheduleAiReminder(context, testReminder)
        }
        return AlarmScheduler.scheduleAiReminder(context, reminder)
    }

    fun deleteAIReminder(reminder: AIReminder) {
        val context = getApplication<Application>()
        AlarmScheduler.cancelAiReminder(context, reminder)
        val updated = _aiReminders.value.filter { it.id != reminder.id }
        saveAIRemindersList(updated)
        Toast.makeText(context, "Removed AI Reminder and canceled associated scheduling alerts.", Toast.LENGTH_SHORT).show()
    }

    /**
     * Search local receipts database.
     */
    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
        viewModelScope.launch {
            if (query.isBlank()) {
                receiptDao.getAllReceipts().collect { _allReceipts.value = it }
            } else {
                receiptDao.searchReceipts("%$query%").collect { _allReceipts.value = it }
            }
        }
    }

    /**
     * Checks if current user has scanned view permissions.
     */
    fun hasScannerAccess(): Boolean {
        // Simulated premium/ad access is a debug-only prototype. Release access must
        // come from verified Play Billing / a real rewarded-ad SDK, neither of which
        // is implemented yet, so release builds cannot freely unlock themselves.
        if (!BuildConfig.DEBUG) return false
        if (_isPremium.value) return true
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        return _lastAdWatched.value == todayStr
    }

    /**
     * Set Premium user status lifetime activation.
     */
    fun activateLifetimePremium() {
        if (!BuildConfig.DEBUG) {
            Toast.makeText(
                getApplication(),
                "Premium purchase is not available in this build yet.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        prefs.isPremiumUser = true
        _isPremium.value = true
        Toast.makeText(getApplication(), "✨ Lifetime Premium Activated successfully! Unlimited scans unlocked.", Toast.LENGTH_LONG).show()
    }

    /**
     * Clears Premium user status for testing monetization mechanics.
     */
    fun debugResetPremium() {
        if (!BuildConfig.DEBUG) return
        prefs.isPremiumUser = false
        prefs.revokeAdWatched()
        _isPremium.value = false
        _lastAdWatched.value = ""
        Toast.makeText(getApplication(), "Premium & Ads reset! Vault locked.", Toast.LENGTH_SHORT).show()
    }

    /**
     * Simulates playing a full AdMob Rewarded Video Ad (with counting down layout).
     */
    fun triggerRewardedAd(onCompleted: () -> Unit) {
        if (!BuildConfig.DEBUG) {
            Toast.makeText(
                getApplication(),
                "Rewarded ads are not available in this build yet.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        _isShowingAd.value = true
        // ViewModel launches a timer inside Compose, but we update status upon completion
    }

    fun completeRewardedAd() {
        if (!BuildConfig.DEBUG) {
            _isShowingAd.value = false
            return
        }
        prefs.recordAdWatchedToday()
        _lastAdWatched.value = prefs.lastAdWatchedDate
        _isShowingAd.value = false
        Toast.makeText(getApplication(), "🎉 Ad complete! Ad Token issued for 24 hours.", Toast.LENGTH_LONG).show()
    }

    fun cancelRewardedAd() {
        _isShowingAd.value = false
        Toast.makeText(getApplication(), "Ad canceled. Complete the video to unlock scanning.", Toast.LENGTH_SHORT).show()
    }

    /**
     * Deletes a receipt from Room Database and cancels its alarm reminder.
     */
    fun deleteReceipt(receipt: Receipt) {
        viewModelScope.launch {
            receiptDao.deleteReceipt(receipt)
            cancelSystemAlarm(receipt)
            Toast.makeText(getApplication(), "Receipt from '${receipt.merchantName}' removed.", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Scans chosen bitmap image payload, calls direct Gemini REST, parses payload,
     * stores in Room local DB, and automatically schedules alerts!
     */
    fun scanAndSaveReceipt(bitmap: Bitmap, onComplete: (Boolean) -> Unit) {
        viewModelScope.launch {
            _isScanning.value = true
            try {
                val base64 = bitmap.toBase64()
                val jsonString = GeminiScanner.scanReceipt(base64)
                
                // Parse extracted json strictly
                val json = JSONObject(jsonString)
                val merchantName = json.optString("merchant_name").trim()
                val amount = json.optString("amount").trim()
                val purchaseDate = json.optString("purchase_date").trim()
                val category = json.optString("category").trim()
                val expiryDate = json.optString("expiry_or_renewal_date").trim()
                val metadata = json.optString("metadata").trim()
                AiResponseValidation.validateReceipt(
                    merchantName,
                    amount,
                    purchaseDate,
                    category,
                    expiryDate
                )

                val receipt = Receipt(
                    merchantName = merchantName,
                    amount = amount,
                    purchaseDate = purchaseDate,
                    category = category,
                    expiryOrRenewalDate = expiryDate,
                    metadata = metadata,
                    imageBase64 = base64
                )

                // Save in offline database
                val rowId = receiptDao.insertReceipt(receipt)
                val savedReceipt = receipt.copy(id = rowId.toInt())

                // Automatically schedule alarm reminder!
                scheduleSystemAlarm(savedReceipt)

                onComplete(true)
            } catch (e: Throwable) {
                Log.e("ReceiptViewModel", "Failed to scan receipt")
                Toast.makeText(getApplication(), e.localizedMessage ?: "Scanning failed. Please retry.", Toast.LENGTH_LONG).show()
                onComplete(false)
            } finally {
                _isScanning.value = false
            }
        }
    }

    /**
     * Triggers CSV sheet compiler exporting and share intent.
     */
    fun exportToCSV() {
        viewModelScope.launch {
            val list = allReceipts.value
            if (list.isEmpty()) {
                Toast.makeText(getApplication(), "Vault is empty! Add records before exporting compilation Sheets.", Toast.LENGTH_SHORT).show()
                return@launch
            }
            ExportHelper.exportReceiptsToCSV(getApplication(), list)
        }
    }

    /**
     * Schedules a receipt reminder two days before expiry (or on expiry morning if
     * that point has passed). Past/invalid dates are not converted into demo alerts.
     */
    fun scheduleSystemAlarm(receipt: Receipt): Boolean =
        AlarmScheduler.scheduleReceipt(getApplication(), receipt)

    private fun cancelSystemAlarm(receipt: Receipt) {
        AlarmScheduler.cancelReceipt(getApplication(), receipt)
    }
}
