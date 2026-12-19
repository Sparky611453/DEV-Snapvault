package com.example.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface ReceiptDao {
    @Query("SELECT * FROM receipts ORDER BY purchaseDate DESC")
    fun getAllReceipts(): Flow<List<Receipt>>

    @Query("SELECT * FROM receipts ORDER BY purchaseDate DESC")
    suspend fun getAllReceiptsOnce(): List<Receipt>

    @Query("SELECT * FROM receipts WHERE merchantName LIKE :query OR metadata LIKE :query OR category LIKE :query ORDER BY purchaseDate DESC")
    fun searchReceipts(query: String): Flow<List<Receipt>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReceipt(receipt: Receipt): Long

    @Delete
    suspend fun deleteReceipt(receipt: Receipt)

    @Query("DELETE FROM receipts WHERE id = :id")
    suspend fun deleteReceiptById(id: Int)
}
