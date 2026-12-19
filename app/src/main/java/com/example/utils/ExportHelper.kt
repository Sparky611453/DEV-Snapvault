package com.example.utils

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.data.Receipt
import java.io.File
import java.io.FileWriter

object ExportHelper {

    /**
     * Generates a structured CSV file representing receipt entries, which can be natively opened
     * in Microsoft Excel or Google Sheets. Then triggers the Android Share Intent.
     */
    fun exportReceiptsToCSV(context: Context, receipts: List<Receipt>) {
        if (receipts.isEmpty()) return

        try {
            val cachePath = File(context.cacheDir, "exports")
            cachePath.mkdirs()
            val file = File(cachePath, "VocaMind_Report_${System.currentTimeMillis()}.csv")
            
            val writer = FileWriter(file)
            // Column Headers formatted for Excel
            writer.append("ID,Merchant Name,Amount,Purchase Date,Category,Expiry or Renewal Date,Metadata\n")

            for (receipt in receipts) {
                // Escape commas inside fields to prevent broken CSV columns
                val name = escapeCsv(receipt.merchantName)
                val rate = escapeCsv(receipt.amount)
                val date = escapeCsv(receipt.purchaseDate)
                val cat = escapeCsv(receipt.category)
                val exp = escapeCsv(receipt.expiryOrRenewalDate)
                val meta = escapeCsv(receipt.metadata)

                writer.append("${receipt.id},$name,$rate,$date,$cat,$exp,$meta\n")
            }
            writer.flush()
            writer.close()

            // Generate content URI using FileProvider
            val fileUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_SUBJECT, "VocaMind AI Transaction Report")
                putExtra(Intent.EXTRA_TEXT, "Here is your exported transaction log containing ${receipts.size} records.")
                putExtra(Intent.EXTRA_STREAM, fileUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            val exportIntent = Intent.createChooser(shareIntent, "Export excel sheet via:")
            exportIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(exportIntent)
        } catch (_: Exception) {
            // Export is user-initiated; avoid logging receipt contents or paths.
        }
    }

    internal fun escapeCsv(value: String): String {
        var clean = value.replace("\n", " ").replace("\r", " ")
        if (clean.contains(",") || clean.contains("\"")) {
            clean = clean.replace("\"", "\"\"")
            clean = "\"$clean\""
        }
        return clean
    }
}
