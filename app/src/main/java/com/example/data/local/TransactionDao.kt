package com.example.data.local

import androidx.room.*
import com.example.data.model.TransactionEntry
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transaction_entries WHERE bookId = :bookId ORDER BY timestamp DESC")
    fun getTransactionsByBook(bookId: Int): Flow<List<TransactionEntry>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransaction(transaction: TransactionEntry)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransactions(transactions: List<TransactionEntry>)

    @Query("SELECT * FROM transaction_entries")
    suspend fun getAllTransactionsSync(): List<TransactionEntry>

    @Query("DELETE FROM transaction_entries")
    suspend fun deleteAllTransactions()

    @Delete
    suspend fun deleteTransaction(transaction: TransactionEntry)

    @Update
    suspend fun updateTransaction(transaction: TransactionEntry)

    @Query("DELETE FROM transaction_entries WHERE bookId = :bookId")
    suspend fun deleteTransactionsByBookId(bookId: Int)
}
