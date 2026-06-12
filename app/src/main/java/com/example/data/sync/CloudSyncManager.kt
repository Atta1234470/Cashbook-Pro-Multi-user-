package com.example.data.sync

import android.util.Log
import com.example.data.model.Book
import com.example.data.model.TransactionEntry
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.MessageDigest
import java.util.Locale

// Data class representing the synced payload in the cloud
data class SyncPayload(
    val email: String,
    val passwordHash: String,
    val regionCode: String,
    val lastUpdatedAt: Long,
    val books: List<Book>,
    val transactions: List<TransactionEntry>
)

object CloudSyncManager {
    private const val TAG = "CloudSyncManager"
    private const val CLOUD_BASE_URL = "https://kvdb.io/simply_cashbook_sync_v2_f81763a8/"

    private val client = OkHttpClient()
    private val moshi = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()
    private val adapter = moshi.adapter(SyncPayload::class.java)

    // Secure MD5 hasher for generating clean resource keys for URLs
    fun md5(input: String): String {
        val md = MessageDigest.getInstance("MD5")
        val bytes = md.digest(input.trim().lowercase(Locale.ROOT).toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    // SHA-256 for password hashing before transit
    fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(input.toByteArray(Charsets.UTF_8))
        return hash.joinToString("") { "%02x".format(it) }
    }

    // Checks if the key exists in the remote database (which means the account exists)
    suspend fun checkAccountExists(email: String): Boolean = withContext(Dispatchers.IO) {
        val key = md5(email)
        val request = Request.Builder()
            .url("$CLOUD_BASE_URL$key")
            .get()
            .build()

        try {
            client.newCall(request).execute().use { response ->
                response.isSuccessful
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking account existence", e)
            false
        }
    }

    // Register a new empty account
    suspend fun registerAccount(email: String, passwordHash: String, regionCode: String): Boolean = withContext(Dispatchers.IO) {
        val key = md5(email)
        val payload = SyncPayload(
            email = email,
            passwordHash = passwordHash,
            regionCode = regionCode,
            lastUpdatedAt = System.currentTimeMillis(),
            books = emptyList(),
            transactions = emptyList()
        )

        val json = adapter.toJson(payload)
        val requestBody = json.toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url("$CLOUD_BASE_URL$key")
            .post(requestBody)
            .build()

        try {
            client.newCall(request).execute().use { response ->
                response.isSuccessful
            }
        } catch (e: Exception) {
            Log.e(TAG, "Registration error", e)
            false
        }
    }

    // Retrieves the sync payload from cloud
    suspend fun fetchSyncPayload(email: String): SyncPayload? = withContext(Dispatchers.IO) {
        val key = md5(email)
        val request = Request.Builder()
            .url("$CLOUD_BASE_URL$key")
            .get()
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val bodyString = response.body?.string()
                    if (!bodyString.isNullOrBlank()) {
                        adapter.fromJson(bodyString)
                    } else {
                        null
                    }
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching payload", e)
            null
        }
    }

    // Uploads the entire updated dataset (books and transactions)
    suspend fun uploadSyncPayload(
        email: String,
        passwordHash: String,
        regionCode: String,
        books: List<Book>,
        transactions: List<TransactionEntry>
    ): Boolean = withContext(Dispatchers.IO) {
        val key = md5(email)
        val payload = SyncPayload(
            email = email,
            passwordHash = passwordHash,
            regionCode = regionCode,
            lastUpdatedAt = System.currentTimeMillis(),
            books = books,
            transactions = transactions
        )

        val json = adapter.toJson(payload)
        val requestBody = json.toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url("$CLOUD_BASE_URL$key")
            .post(requestBody)
            .build()

        try {
            client.newCall(request).execute().use { response ->
                response.isSuccessful
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error uploading sync payload", e)
            false
        }
    }
}
