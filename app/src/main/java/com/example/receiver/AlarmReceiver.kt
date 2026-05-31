package com.example.receiver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.example.data.Receipt

class AlarmReceiver : BroadcastReceiver() {
    companion object {
        const val CHANNEL_ID = "vocamind_alerts"
        const val CHANNEL_NAME = "VocaMind AI Alerts"
        const val EXTRA_RECEIPT_ID = "extra_receipt_id"
        const val EXTRA_MERCHANT_NAME = "extra_merchant_name"
        const val EXTRA_AMOUNT = "extra_amount"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val isAiReminder = intent.getBooleanExtra("is_ai_reminder", false)
        if (isAiReminder) {
            val aiId = intent.getStringExtra("ai_id") ?: "ai_reminder"
            val aiTitle = intent.getStringExtra("ai_title") ?: "VocaMind AI Reminder"
            val aiBody = intent.getStringExtra("ai_body") ?: ""
            val aiUrl = intent.getStringExtra("ai_url") ?: "https://www.youtube.com"
            val aiButtonLabel = intent.getStringExtra("ai_button_label") ?: "Open Link"

            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Urgent reminder alarms for subscription renewals and warranty expirations."
                }
                notificationManager.createNotificationChannel(channel)
            }

            // Launch URL direct activity action
            val urlIntent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(aiUrl)).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val urlPendingIntent = PendingIntent.getActivity(
                context,
                aiId.hashCode(),
                urlIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(aiTitle)
                .setContentText(aiBody)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .addAction(android.R.drawable.ic_menu_view, aiButtonLabel, urlPendingIntent)

            notificationManager.notify(aiId.hashCode(), builder.build())
            return
        }

        val receiptId = intent.getIntExtra(EXTRA_RECEIPT_ID, 0)
        val merchantName = intent.getStringExtra(EXTRA_MERCHANT_NAME) ?: "Receipt Subscription"
        val amount = intent.getStringExtra(EXTRA_AMOUNT) ?: ""

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // Create Channel for SDK >= 26
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Urgent reminder alarms for subscription renewals and warranty expirations."
            }
            notificationManager.createNotificationChannel(channel)
        }

        // Action 1: Mark As Paid action
        val markPaidIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_MARK_PAID
            putExtra(EXTRA_RECEIPT_ID, receiptId)
        }
        val markPaidPendingIntent = PendingIntent.getBroadcast(
            context,
            receiptId * 10 + 1,
            markPaidIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Action 2: Snooze alarm for 1 Day
        val snoozeIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_SNOOZE
            putExtra(EXTRA_RECEIPT_ID, receiptId)
            putExtra(EXTRA_MERCHANT_NAME, merchantName)
            putExtra(EXTRA_AMOUNT, amount)
        }
        val snoozePendingIntent = PendingIntent.getBroadcast(
            context,
            receiptId * 10 + 2,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Build notification
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("VocaMind AI Alert ⏰")
            .setContentText("Check! Renewal for '$merchantName' ($amount) is due in 2 days!")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .addAction(android.R.drawable.ic_menu_save, "Mark as Paid", markPaidPendingIntent)
            .addAction(android.R.drawable.ic_menu_recent_history, "Snooze", snoozePendingIntent)

        notificationManager.notify(receiptId, builder.build())
    }
}
