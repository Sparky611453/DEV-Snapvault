package com.example.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.AIReminder
import com.example.data.AppDatabase
import com.example.data.PreferencesManager
import com.example.utils.AlarmScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONArray

/** Restores future receipt and AI reminder alarms after a device restart. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                AppDatabase.getDatabase(appContext).receiptDao().getAllReceiptsOnce()
                    .forEach { AlarmScheduler.scheduleReceipt(appContext, it) }

                val remindersJson = PreferencesManager(appContext).aiRemindersJson
                val array = JSONArray(remindersJson)
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val reminder = AIReminder(
                        id = obj.optString("id"),
                        title = obj.optString("title"),
                        description = obj.optString("description"),
                        targetLocalTime = obj.optString("targetLocalTime"),
                        actionType = obj.optString("actionType", "SimpleAlert"),
                        deepLinkUrl = obj.optString("deepLinkUrl"),
                        body = obj.optString("body"),
                        buttonLabel = obj.optString("buttonLabel", "Open"),
                        isTriggered = obj.optBoolean("isTriggered", false),
                        createdAt = obj.optLong("createdAt", 0L)
                    )
                    if (reminder.id.isNotBlank() && !reminder.isTriggered) {
                        AlarmScheduler.scheduleAiReminder(appContext, reminder)
                    }
                }
            } catch (_: Exception) {
                // Boot restoration is best-effort; individual past/invalid alarms are skipped.
            } finally {
                pendingResult.finish()
            }
        }
    }
}
