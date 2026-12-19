package com.example.receiver

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.example.utils.AlarmScheduler

class NotificationActionReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_MARK_PAID = "com.example.snapvault.ACTION_MARK_PAID"
        const val ACTION_SNOOZE = "com.example.snapvault.ACTION_SNOOZE"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val receiptId = intent.getIntExtra(AlarmReceiver.EXTRA_RECEIPT_ID, 0)
        val merchantName = intent.getStringExtra(AlarmReceiver.EXTRA_MERCHANT_NAME) ?: "Receipt"
        val amount = intent.getStringExtra(AlarmReceiver.EXTRA_AMOUNT) ?: ""

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancel(receiptId) // Dimiss the notification tray item

        when (intent.action) {
            ACTION_MARK_PAID -> {
                // In a production app you'd update database status logic here
                Toast.makeText(context, "🧾 '$merchantName' transaction updated & marked as paid!", Toast.LENGTH_LONG).show()
            }
            ACTION_SNOOZE -> {
                val snoozeTime = System.currentTimeMillis() + 60 * 60 * 1000L
                val alarmIntent = Intent(context, AlarmReceiver::class.java).apply {
                    putExtra(AlarmReceiver.EXTRA_RECEIPT_ID, receiptId)
                    putExtra(AlarmReceiver.EXTRA_MERCHANT_NAME, "$merchantName [Snoozed]")
                    putExtra(AlarmReceiver.EXTRA_AMOUNT, amount)
                }
                val pendingIntent = android.app.PendingIntent.getBroadcast(
                    context,
                    receiptId,
                    alarmIntent,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
                )
                if (AlarmScheduler.schedule(context, snoozeTime, pendingIntent)) {
                    Toast.makeText(context, "Snoozed alert for '$merchantName' by 1 hour.", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Could not reschedule this alert.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
