package com.example.ui

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.*
import com.example.data.GeminiScanner.toBase64
import com.example.receiver.AlarmReceiver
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

    private val _isPremium = MutableStateFlow(prefs.isPremiumUser)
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
        } catch (e: Exception) {
            e.printStackTrace()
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
                
                val title = json.optString("reminder_title", "AI Smart Reminder")
                val description = json.optString("event_description", "No description parsed")
                val targetLocalTime = json.optString("target_local_time", currentLocalTime)
                val actionType = json.optString("action_type", "DeepLink")
                val deepLinkUrl = json.optString("deep_link_url", "https://www.youtube.com/@CazeTV")
                
                val notificationPayload = json.optJSONObject("notification_payload")
                val body = notificationPayload?.optString("body", "Stream reminder trigger!") ?: "Stream reminder trigger!"
                val buttonLabel = notificationPayload?.optString("button_label", "Watch Live") ?: "Watch Live"
                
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

                // Schedule alarm!
                scheduleAIReminderAlarm(reminder)

                onComplete(true)
            } catch (e: Exception) {
                Log.e("ReceiptViewModel", "Failed to parse smart reminder", e)
                Toast.makeText(context, "Failed to analyze voice command: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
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
                
                val title = json.optString("reminder_title", "AI Smart Reminder")
                val description = json.optString("event_description", "No description parsed")
                val targetLocalTime = json.optString("target_local_time", currentLocalTime)
                val actionType = json.optString("action_type", "DeepLink")
                val deepLinkUrl = json.optString("deep_link_url", "https://www.youtube.com/@CazeTV")
                
                val notificationPayload = json.optJSONObject("notification_payload")
                val body = notificationPayload?.optString("body", "Stream reminder trigger!") ?: "Stream reminder trigger!"
                val buttonLabel = notificationPayload?.optString("button_label", "Watch Live") ?: "Watch Live"
                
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
                Log.e("ReceiptViewModel", "Failed to parse smart reminder intent", e)
                onResult(null)
            } finally {
                _isAnalyzingReminder.value = false
            }
        }
    }

    fun commitAndScheduleAIReminder(reminder: AIReminder) {
        val context = getApplication<Application>()
        val updatedList = _aiReminders.value.toMutableList()
        updatedList.add(reminder)
        saveAIRemindersList(updatedList)
        scheduleAIReminderAlarm(reminder)
        Toast.makeText(context, "Successfully Scheduled: ${reminder.title}", Toast.LENGTH_SHORT).show()
    }

    fun scheduleAIReminderAlarm(reminder: AIReminder, immediately: Boolean = false) {
        val context = getApplication<Application>()
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra("is_ai_reminder", true)
            putExtra("ai_id", reminder.id)
            putExtra("ai_title", reminder.title)
            putExtra("ai_body", reminder.body)
            putExtra("ai_action_type", reminder.actionType)
            putExtra("ai_url", reminder.deepLinkUrl)
            putExtra("ai_button_label", reminder.buttonLabel)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            reminder.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        var triggerTime: Long = 0
        if (immediately) {
            triggerTime = System.currentTimeMillis() + 5_000 // 5 seconds demo
        } else {
            val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
            try {
                val parsedDate = format.parse(reminder.targetLocalTime)
                if (parsedDate != null) {
                    triggerTime = parsedDate.time
                    // If calculated alarm is in the past, trigger in 5 seconds
                    if (triggerTime <= System.currentTimeMillis()) {
                        triggerTime = System.currentTimeMillis() + 5_000
                        Log.d("ReceiptViewModel", "Past target scheduled +5s for demo.")
                    }
                } else {
                    triggerTime = System.currentTimeMillis() + 5_000
                }
            } catch (e: Exception) {
                triggerTime = System.currentTimeMillis() + 5_000
            }
        }

        try {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerTime,
                pendingIntent
            )
            Log.d("ReceiptViewModel", "AI reminder registered for ${reminder.id} on timestamp $triggerTime")
        } catch (e: SecurityException) {
            Log.e("ReceiptViewModel", "Exact alarm security exception", e)
        }
    }

    fun deleteAIReminder(reminder: AIReminder) {
        val context = getApplication<Application>()
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, AlarmReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            reminder.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(pendingIntent)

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
        if (_isPremium.value) return true
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        return _lastAdWatched.value == todayStr
    }

    /**
     * Set Premium user status lifetime activation.
     */
    fun activateLifetimePremium() {
        prefs.isPremiumUser = true
        _isPremium.value = true
        Toast.makeText(getApplication(), "✨ Lifetime Premium Activated successfully! Unlimited scans unlocked.", Toast.LENGTH_LONG).show()
    }

    /**
     * Clears Premium user status for testing monetization mechanics.
     */
    fun debugResetPremium() {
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
        _isShowingAd.value = true
        // ViewModel launches a timer inside Compose, but we update status upon completion
    }

    fun completeRewardedAd() {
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
                val merchantName = json.optString("merchant_name", "Unknown Merchant")
                val amount = json.optString("amount", "$0.00")
                val purchaseDate = json.optString("purchase_date", SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()))
                val category = json.optString("category", "Proof of Payment")
                val expiryDate = json.optString("expiry_or_renewal_date", purchaseDate)
                val metadata = json.optString("metadata", "")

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
                Log.e("ReceiptViewModel", "Failed to scan receipt", e)
                Toast.makeText(getApplication(), "Scanning error: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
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
     * Schedules native exact offline notification system alarm 2 days prior to expiry.
     * Uses automatic 5-seconds demo window trigger if expiration has already occurred or is too close.
     */
    fun scheduleSystemAlarm(receipt: Receipt) {
        val context = getApplication<Application>()
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(AlarmReceiver.EXTRA_RECEIPT_ID, receipt.id)
            putExtra(AlarmReceiver.EXTRA_MERCHANT_NAME, receipt.merchantName)
            putExtra(AlarmReceiver.EXTRA_AMOUNT, receipt.amount)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            receipt.id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val format = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        var triggerTime: Long = 0

        try {
            val expiryDate = format.parse(receipt.expiryOrRenewalDate)
            if (expiryDate != null) {
                val calendar = Calendar.getInstance().apply {
                    time = expiryDate
                    add(Calendar.DAY_OF_YEAR, -2) // 2 days prior
                }
                
                triggerTime = calendar.timeInMillis
                
                // Demo Logic: If calculated alarm date is in the past, default to a 5-sec demo trigger delay
                // so the developer can see/evaluate system alerts instantly in the notifications drawer panel!
                if (triggerTime <= System.currentTimeMillis()) {
                    triggerTime = System.currentTimeMillis() + 5_000 // 5 seconds from now
                    Log.d("ReceiptViewModel", "Scheduled reminder instantly (+5s) for ${receipt.merchantName} since calculated alarm date was overdue.")
                }
            } else {
                triggerTime = System.currentTimeMillis() + 5_000
            }
        } catch (e: Exception) {
            triggerTime = System.currentTimeMillis() + 5_000
        }

        try {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerTime,
                pendingIntent
            )
            Log.d("ReceiptViewModel", "System alert registered for receipt ${receipt.id} on timestamp $triggerTime")
        } catch (e: SecurityException) {
            Log.e("ReceiptViewModel", "SecurityException scheduling exact alarm", e)
        }
    }

    /**
     * Cancels an existing alarm from alarm manager workspace.
     */
    private fun cancelSystemAlarm(receipt: Receipt) {
        val context = getApplication<Application>()
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, AlarmReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            receipt.id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(pendingIntent)
    }
}
