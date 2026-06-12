package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.model.Book
import com.example.data.model.TransactionEntry
import com.example.data.repository.CashBookRepository
import com.example.data.sync.CloudSyncManager
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class CashBookViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: CashBookRepository

    // Base Live Flows
    val booksState: StateFlow<List<Book>>
    private val _selectedBookId = MutableStateFlow<Int?>(null)
    val selectedBookId = _selectedBookId.asStateFlow()

    // Filter controls
    private val _filterType = MutableStateFlow("all") // "all", "in", "out"
    val filterType = _filterType.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery = _searchQuery.asStateFlow()

    // Combined Flow: Transactions for Selected Book
    @OptIn(ExperimentalCoroutinesApi::class)
    val transactionsState: StateFlow<List<TransactionEntry>> = _selectedBookId
        .flatMapLatest { bookId ->
            if (bookId == null) {
                flowOf(emptyList())
            } else {
                repository.getTransactionsByBook(bookId)
            }
        }
        .combine(_filterType) { transactions, filter ->
            when (filter) {
                "in" -> transactions.filter { it.type == "in" }
                "out" -> transactions.filter { it.type == "out" }
                else -> transactions
            }
        }
        .combine(_searchQuery) { transactions, query ->
            if (query.isBlank()) {
                transactions
            } else {
                transactions.filter { it.details.contains(query, ignoreCase = true) }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // UI and System Settings
    private val _isDarkMode = MutableStateFlow(true) // Default to elegant dark mode
    val isDarkMode = _isDarkMode.asStateFlow()

    // Region setting details
    data class RegionSetting(
        val code: String,
        val countryName: String,
        val currencyName: String,
        val symbol: String,
        val flag: String
    )

    val regionsList = listOf(
        RegionSetting("IN", "India", "Rupee", "₹", "🇮🇳"),
        RegionSetting("PK", "Pakistan", "Rupee", "Rs.", "🇵🇰"),
        RegionSetting("BD", "Bangladesh", "Taka", "৳", "🇧🇩"),
        RegionSetting("US", "United States", "Dollar", "$", "🇺🇸"),
        RegionSetting("GB", "United Kingdom", "Pound", "£", "🇬🇧"),
        RegionSetting("SA", "Saudi Arabia", "Riyal", "SR", "🇸🇦"),
        RegionSetting("AE", "UAE", "Dirham", "DH", "🇦🇪"),
        RegionSetting("EU", "Europe", "Euro", "€", "🇪🇺")
    )

    // Passcode Security state and configuration preferences
    private val sharedPrefs = application.getSharedPreferences("secure_vault_prefs", Context.MODE_PRIVATE)

    // Cloud Authentication and Backup statuses
    private val _userEmail = MutableStateFlow(sharedPrefs.getString("user_email", null))
    val userEmail = _userEmail.asStateFlow()

    private val _isCloudLoggedIn = MutableStateFlow(!_userEmail.value.isNullOrBlank())
    val isCloudLoggedIn = _isCloudLoggedIn.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing = _isSyncing.asStateFlow()

    private val _lastSyncedTime = MutableStateFlow(sharedPrefs.getLong("last_synced_time", 0L))
    val lastSyncedTime = _lastSyncedTime.asStateFlow()

    private val _selectedRegion = MutableStateFlow(sharedPrefs.getString("user_region", "IN") ?: "IN")
    val selectedRegion = _selectedRegion.asStateFlow()

    private val _hasSelectedRegionBefore = MutableStateFlow(sharedPrefs.getBoolean("has_set_region", false))
    val hasSelectedRegionBefore = _hasSelectedRegionBefore.asStateFlow()

    fun completeRegionSetup(regionCode: String) {
        sharedPrefs.edit()
            .putString("user_region", regionCode)
            .putBoolean("has_set_region", true)
            .apply()
        _selectedRegion.value = regionCode
        _hasSelectedRegionBefore.value = true
        triggerBackgroundCloudSync()
    }

    fun updateRegion(regionCode: String) {
        sharedPrefs.edit().putString("user_region", regionCode).apply()
        _selectedRegion.value = regionCode
        triggerBackgroundCloudSync()
    }

    private val _isAppLocked = MutableStateFlow(false)
    val isAppLocked = _isAppLocked.asStateFlow()

    private val _isUserAuthenticated = MutableStateFlow(false)
    val isUserAuthenticated = _isUserAuthenticated.asStateFlow()

    init {
        val database = AppDatabase.getDatabase(application)
        repository = CashBookRepository(database.bookDao(), database.transactionDao())
        booksState = repository.allBooks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

        // Initial setup for default core book if none exists
        viewModelScope.launch {
            booksState.collectLatest { books ->
                if (books.isEmpty()) {
                    val defaultId = repository.insertBook(Book(name = "Personal CashBook"))
                    _selectedBookId.value = defaultId.toInt()
                } else if (_selectedBookId.value == null) {
                    _selectedBookId.value = books.first().id
                }
            }
        }

        // Setup security state
        val savedPin = sharedPrefs.getString("app_passcode_pin", null)
        if (!savedPin.isNullOrBlank()) {
            _isAppLocked.value = true
        }
    }

    // Book Actions
    fun selectBook(bookId: Int) {
        _selectedBookId.value = bookId
    }

    fun addBook(name: String) {
        viewModelScope.launch {
            val id = repository.insertBook(Book(name = name))
            _selectedBookId.value = id.toInt()
            triggerBackgroundCloudSync()
        }
    }

    fun deleteBook(book: Book) {
        viewModelScope.launch {
            repository.deleteBook(book)
            if (_selectedBookId.value == book.id) {
                _selectedBookId.value = booksState.value.firstOrNull { it.id != book.id }?.id
            }
            triggerBackgroundCloudSync()
        }
    }

    fun renameBook(book: Book, newName: String) {
        viewModelScope.launch {
            repository.updateBook(book.copy(name = newName))
            triggerBackgroundCloudSync()
        }
    }

    // Transaction Actions
    fun addTransaction(details: String, amount: Double, type: String, timestamp: Long, billImagePath: String?) {
        val currentId = _selectedBookId.value ?: return
        viewModelScope.launch {
            val entry = TransactionEntry(
                bookId = currentId,
                details = details,
                amount = amount,
                type = type,
                timestamp = timestamp,
                billImagePath = billImagePath
            )
            repository.insertTransaction(entry)
            triggerBackgroundCloudSync()
        }
    }

    fun updateTransaction(entry: TransactionEntry) {
        viewModelScope.launch {
            repository.updateTransaction(entry)
            triggerBackgroundCloudSync()
        }
    }

    fun deleteTransaction(entry: TransactionEntry) {
        viewModelScope.launch {
            repository.deleteTransaction(entry)
            triggerBackgroundCloudSync()
        }
    }

    // Filter Actions
    fun setFilterType(type: String) {
        _filterType.value = type
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    // Styling Modes
    fun toggleTheme() {
        _isDarkMode.value = !_isDarkMode.value
    }

    // Security - PIN App Locker Management
    fun setupPin(newPin: String?) {
        sharedPrefs.edit().putString("app_passcode_pin", newPin).apply()
        _isAppLocked.value = !newPin.isNullOrBlank()
        _isUserAuthenticated.value = newPin.isNullOrBlank()
    }

    fun getSavedPin(): String? {
        return sharedPrefs.getString("app_passcode_pin", null)
    }

    fun authenticateWithPin(pin: String): Boolean {
        val savedPin = sharedPrefs.getString("app_passcode_pin", null)
        val success = savedPin == pin
        if (success) {
            _isUserAuthenticated.value = true
        }
        return success
    }

    fun lockSecurely() {
        if (_isAppLocked.value) {
            _isUserAuthenticated.value = false
        }
    }

    // Background cloud sync trigger helper
    fun triggerBackgroundCloudSync() {
        if (_isCloudLoggedIn.value) {
            viewModelScope.launch {
                try {
                    val email = _userEmail.value ?: return@launch
                    val pwdHash = sharedPrefs.getString("user_pwd_hash", "") ?: ""
                    val region = _selectedRegion.value
                    val localData = repository.getAllDataSync()
                    val success = CloudSyncManager.uploadSyncPayload(email, pwdHash, region, localData.first, localData.second)
                    if (success) {
                        val now = System.currentTimeMillis()
                        _lastSyncedTime.value = now
                        sharedPrefs.edit().putLong("last_synced_time", now).apply()
                        Log.d("CashBookViewModel", "Background sync completed successfully ✓")
                    }
                } catch (e: Exception) {
                    Log.e("CashBookViewModel", "Background sync failed", e)
                }
            }
        }
    }

    // Cloud Register User
    suspend fun registerUserCloud(email: String, password: String): String? {
        val emailClean = email.trim().lowercase()
        if (emailClean.isBlank() || password.length < 6) {
            return "Email correct aur password minimum 6 structures ka hona chahiye!"
        }
        _isSyncing.value = true
        val exists = CloudSyncManager.checkAccountExists(emailClean)
        if (exists) {
            _isSyncing.value = false
            return "Account pehle se mojud hai! Login karein."
        }
        val pwdHash = CloudSyncManager.sha256(password)
        val success = CloudSyncManager.registerAccount(emailClean, pwdHash, _selectedRegion.value)
        if (success) {
            sharedPrefs.edit()
                .putString("user_email", emailClean)
                .putString("user_pwd_hash", pwdHash)
                .putBoolean("has_set_region", true)
                .apply()
            
            _userEmail.value = emailClean
            _isCloudLoggedIn.value = true
            
            // Upload local data as the base cloud set
            val localData = repository.getAllDataSync()
            CloudSyncManager.uploadSyncPayload(emailClean, pwdHash, _selectedRegion.value, localData.first, localData.second)
            _lastSyncedTime.value = System.currentTimeMillis()
            sharedPrefs.edit().putLong("last_synced_time", _lastSyncedTime.value).apply()
            
            _isSyncing.value = false
            return null
        } else {
            _isSyncing.value = false
            return "Server connection failed. Internet/Server connection check karein!"
        }
    }

    // Cloud Login User & Restore Data
    suspend fun loginUserCloud(email: String, password: String): String? {
        val emailClean = email.trim().lowercase()
        if (emailClean.isBlank() || password.isBlank()) {
            return "Email aur password khali nahi ho sakte!"
        }
        _isSyncing.value = true
        val payload = CloudSyncManager.fetchSyncPayload(emailClean)
        if (payload == null) {
            _isSyncing.value = false
            return "Account nahi mila! Email check karein ya sign up karein."
        }
        val pwdHash = CloudSyncManager.sha256(password)
        if (payload.passwordHash != pwdHash) {
            _isSyncing.value = false
            return "Ghalat password! Baraye meharbani sahi password enter karein."
        }
        
        sharedPrefs.edit()
            .putString("user_email", emailClean)
            .putString("user_pwd_hash", pwdHash)
            .putString("user_region", payload.regionCode)
            .putBoolean("has_set_region", true)
            .apply()
        
        _selectedRegion.value = payload.regionCode
        _hasSelectedRegionBefore.value = true
        _userEmail.value = emailClean
        _isCloudLoggedIn.value = true
        
        // Wipe and restore Room database tables with fetched records
        repository.restoreDataSync(payload.books, payload.transactions)
        
        // Set selected book id to the first restored book
        val firstBook = payload.books.firstOrNull()
        if (firstBook != null) {
            _selectedBookId.value = firstBook.id
        }
        
        _lastSyncedTime.value = payload.lastUpdatedAt
        sharedPrefs.edit().putLong("last_synced_time", _lastSyncedTime.value).apply()
        
        _isSyncing.value = false
        return null
    }

    fun logoutUserCloud() {
        sharedPrefs.edit()
            .remove("user_email")
            .remove("user_pwd_hash")
            .remove("last_synced_time")
            .apply()
        _userEmail.value = null
        _isCloudLoggedIn.value = false
        _lastSyncedTime.value = 0L
    }
}
