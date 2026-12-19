package com.example.utils

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.data.AIReminder
import com.example.data.AiResponseValidation
import com.example.data.Receipt
import com.example.receiver.AlarmReceiver
import java.util.Calendar

/** Central alarm scheduling with an inexact fallback when exact alarms are unavailable. */
object AlarmScheduler {

    fun schedule(context: Context, triggerAtMillis: Long, pendingIntent: PendingIntent): Boolean {
        if (triggerAtMillis <= System.currentTimeMillis()) return false
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            } else {
                // Reminders still work, but Android may batch/delay them until exact-alarm
                // permission is granted in system settings.
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            }
            true
        } catch (_: SecurityException) {
            try {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
                true
            } catch (_: SecurityException) {
                false
            }
        }
    }

    fun scheduleReceipt(context: Context, receipt: Receipt): Boolean {
        val expiryMillis = AiResponseValidation.parseStrictDate(
            receipt.expiryOrRenewalDate,
            "yyyy-MM-dd"
        ) ?: return false
        val trigger = Calendar.getInstance().apply {
            timeInMillis = expiryMillis
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -2)
        }
        // If the two-days-before point has passed but expiry is still ahead, remind on
        // the expiry morning instead of firing a misleading demo notification now.
        if (trigger.timeInMillis <= System.currentTimeMillis()) {
            trigger.timeInMillis = expiryMillis
            trigger.set(Calendar.HOUR_OF_DAY, 9)
            trigger.set(Calendar.MINUTE, 0)
            trigger.set(Calendar.SECOND, 0)
            trigger.set(Calendar.MILLISECOND, 0)
        }
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(AlarmReceiver.EXTRA_RECEIPT_ID, receipt.id)
            putExtra(AlarmReceiver.EXTRA_MERCHANT_NAME, receipt.merchantName)
            putExtra(AlarmReceiver.EXTRA_AMOUNT, receipt.amount)
        }
        return schedule(context, trigger.timeInMillis, pendingIntent(context, receipt.id, intent))
    }

    fun cancelReceipt(context: Context, receipt: Receipt) {
        cancel(context, receipt.id, Intent(context, AlarmReceiver::class.java))
    }

    fun scheduleAiReminder(context: Context, reminder: AIReminder): Boolean {
        val trigger = AiResponseValidation.parseStrictDate(
            reminder.targetLocalTime,
            "yyyy-MM-dd HH:mm:ss"
        ) ?: return false
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra("is_ai_reminder", true)
            putExtra("ai_id", reminder.id)
            putExtra("ai_title", reminder.title)
            putExtra("ai_body", reminder.body)
            putExtra("ai_action_type", reminder.actionType)
            putExtra("ai_url", reminder.deepLinkUrl)
            putExtra("ai_button_label", reminder.buttonLabel)
        }
        return schedule(context, trigger, pendingIntent(context, reminder.id.hashCode(), intent))
    }

    fun cancelAiReminder(context: Context, reminder: AIReminder) {
        cancel(context, reminder.id.hashCode(), Intent(context, AlarmReceiver::class.java))
    }

    private fun pendingIntent(context: Context, requestCode: Int, intent: Intent): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun cancel(context: Context, requestCode: Int, intent: Intent) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(pendingIntent(context, requestCode, intent))
    }
}
