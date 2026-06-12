package com.example.data.repository

import com.example.data.local.BookDao
import com.example.data.local.TransactionDao
import com.example.data.model.Book
import com.example.data.model.TransactionEntry
import kotlinx.coroutines.flow.Flow

class CashBookRepository(
    private val bookDao: BookDao,
    private val transactionDao: TransactionDao
) {
    val allBooks: Flow<List<Book>> = bookDao.getAllBooks()

    fun getTransactionsByBook(bookId: Int): Flow<List<TransactionEntry>> {
        return transactionDao.getTransactionsByBook(bookId)
    }

    suspend fun insertBook(book: Book): Long {
        return bookDao.insertBook(book)
    }

    suspend fun deleteBook(book: Book) {
        bookDao.deleteBook(book)
    }

    suspend fun updateBook(book: Book) {
        bookDao.updateBook(book)
    }

    suspend fun insertTransaction(transaction: TransactionEntry) {
        transactionDao.insertTransaction(transaction)
    }

    suspend fun getAllDataSync(): Pair<List<Book>, List<TransactionEntry>> {
        return Pair(bookDao.getAllBooksSync(), transactionDao.getAllTransactionsSync())
    }

    suspend fun restoreDataSync(books: List<Book>, transactions: List<TransactionEntry>) {
        transactionDao.deleteAllTransactions()
        bookDao.deleteAllBooks()
        bookDao.insertBooks(books)
        transactionDao.insertTransactions(transactions)
    }

    suspend fun deleteTransaction(transaction: TransactionEntry) {
        transactionDao.deleteTransaction(transaction)
    }

    suspend fun updateTransaction(transaction: TransactionEntry) {
        transactionDao.updateTransaction(transaction)
    }
}
