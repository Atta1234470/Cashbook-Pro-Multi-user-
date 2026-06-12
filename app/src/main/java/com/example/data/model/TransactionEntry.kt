package com.example.data.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "transaction_entries",
    foreignKeys = [
        ForeignKey(
            entity = Book::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["bookId"])]
)
data class TransactionEntry(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val bookId: Int,
    val details: String,
    val amount: Double,
    val type: String, // "in" or "out"
    val timestamp: Long = System.currentTimeMillis(),
    val billImagePath: String? = null
)
