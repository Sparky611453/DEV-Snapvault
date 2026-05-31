package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.io.Serializable

@Entity(tableName = "receipts")
data class Receipt(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val merchantName: String,
    val amount: String,
    val purchaseDate: String,    // YYYY-MM-DD
    val category: String,        // "Digital Subscription" / "Physical Warranty" / "Proof of Payment"
    val expiryOrRenewalDate: String,  // YYYY-MM-DD
    val metadata: String,
    val imageBase64: String = "" // Optional Base64 or template identifier
) : Serializable

data class AIReminder(
    val id: String,
    val title: String,
    val description: String,
    val targetLocalTime: String, // YYYY-MM-DD HH:MM:SS
    val actionType: String,      // "DeepLink" / "OpenApp" / "SimpleAlert"
    val deepLinkUrl: String,
    val body: String,
    val buttonLabel: String,
    val isTriggered: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
) : Serializable
