package com.example.receiver

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast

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
                // Re-program the alarm in AlarmManager for + 10 seconds (for fast prototype demonstration)
                val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                val snoozeTime = System.currentTimeMillis() + 10_000 // 10 seconds demo snooze

                val alarmIntent = Intent(context, AlarmReceiver::class.java).apply {
                    putExtra(AlarmReceiver.EXTRA_RECEIPT_ID, receiptId)
                    putExtra(AlarmReceiver.EXTRA_MERCHANT_NAME, "$merchantName [Snoozed]")
                    putExtra(AlarmReceiver.EXTRA_AMOUNT, amount)
                }

                val pendingIntent = PendingIntent.getBroadcast(
                    context,
                    receiptId,
                    alarmIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                try {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        snoozeTime,
                        pendingIntent
                    )
                    Toast.makeText(context, "Snoozed alert for '$merchantName' by 10s for demo!", Toast.LENGTH_SHORT).show()
                } catch (e: SecurityException) {
                    Toast.makeText(context, "Permission error rescheduling exact alarm", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
