package com.example

import com.example.data.AiResponseValidation
import com.example.utils.ExportHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class AiResponseValidationTest {

    @Test
    fun cleanJsonResponse_removesMarkdownFence() {
        assertEquals(
            "{\"merchant_name\":\"Shop\"}",
            AiResponseValidation.cleanJsonResponse("```json\n{\"merchant_name\":\"Shop\"}\n```")
        )
    }

    @Test
    fun cleanJsonResponse_rejectsNonObject() {
        assertThrows(IllegalArgumentException::class.java) {
            AiResponseValidation.cleanJsonResponse("not json")
        }
    }

    @Test
    fun strictDate_rejectsImpossibleDate() {
        assertNull(AiResponseValidation.parseStrictDate("2026-02-30", "yyyy-MM-dd"))
        assertNotNull(AiResponseValidation.parseStrictDate("2026-02-28", "yyyy-MM-dd"))
    }

    @Test
    fun validateReceipt_rejectsExpiryBeforePurchase() {
        assertThrows(IllegalArgumentException::class.java) {
            AiResponseValidation.validateReceipt(
                merchantName = "Shop",
                amount = "1500 BDT",
                purchaseDate = "2026-06-01",
                category = "Proof of Payment",
                expiryOrRenewalDate = "2026-05-01"
            )
        }
    }

    @Test
    fun validateReminder_rejectsPastTimeAndHttpLink() {
        val now = AiResponseValidation.parseStrictDate("2026-06-01 10:00:00", "yyyy-MM-dd HH:mm:ss")!!
        assertThrows(IllegalArgumentException::class.java) {
            AiResponseValidation.validateReminder(
                title = "Call",
                targetLocalTime = "2026-06-01 09:00:00",
                actionType = "SimpleAlert",
                deepLinkUrl = "",
                nowMillis = now
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiResponseValidation.validateReminder(
                title = "Watch",
                targetLocalTime = "2026-06-01 11:00:00",
                actionType = "DeepLink",
                deepLinkUrl = "http://example.com",
                nowMillis = now
            )
        }
    }

    @Test
    fun escapeCsv_quotesCommasAndQuotes() {
        assertEquals("plain", ExportHelper.escapeCsv("plain"))
        assertEquals("\"a,b\"", ExportHelper.escapeCsv("a,b"))
        assertEquals("\"a\"\"b\"", ExportHelper.escapeCsv("a\"b"))
        assertEquals("a b", ExportHelper.escapeCsv("a\nb"))
    }
}
