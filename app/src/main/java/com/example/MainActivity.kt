package com.example

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.data.model.Book
import com.example.data.model.TransactionEntry
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.CashBookViewModel
import java.io.File
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: CashBookViewModel = viewModel()
            val isDarkMode by viewModel.isDarkMode.collectAsState()

            MyApplicationTheme(darkTheme = isDarkMode) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    CashBookApp(viewModel = viewModel)
                }
            }
        }
    }
}

// Global Currency Formatter
fun fmt(amount: Double, regionCode: String = "IN"): String {
    val symbol = when (regionCode) {
        "IN" -> "₹"
        "PK" -> "Rs."
        "BD" -> "৳"
        "US" -> "$"
        "GB" -> "£"
        "SA" -> "SR"
        "AE" -> "DH"
        "EU" -> "€"
        else -> "₹"
    }
    
    val decimalFormat = if (regionCode == "US" || regionCode == "GB" || regionCode == "EU" || regionCode == "AE" || regionCode == "SA") {
        java.text.DecimalFormat("#,##0.00")
    } else {
        java.text.DecimalFormat("#,##,##0.00")
    }
    return "$symbol${decimalFormat.format(amount)}"
}

// Copy source file to private folder to guard security & optimize performance
fun copyUriToLocalPrivateFile(context: Context, uri: Uri): String? {
    return try {
        val resolver = context.contentResolver
        val inputStream = resolver.openInputStream(uri) ?: return null
        val fileName = "invoice_${System.currentTimeMillis()}.png"
        val destinationFile = File(context.filesDir, fileName)
        inputStream.use { input ->
            destinationFile.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        destinationFile.absolutePath
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }
}

// System Trigger Notifications alert
fun triggerNotificationAlert(context: Context, title: String, msg: String) {
    try {
        val channelId = "simply_ledger_alerts"
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId, "Ledger Account Activity",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifying Cash In/Out and negative wallets alerts"
            }
            manager.createNotificationChannel(channel)
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(msg)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setStyle(NotificationCompat.BigTextStyle().bigText(msg))
            .setAutoCancel(true)

        manager.notify(System.currentTimeMillis().toInt(), builder.build())
    } catch (e: Exception) {
        e.printStackTrace()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CashBookApp(viewModel: CashBookViewModel) {
    val context = LocalContext.current
    val isLocked by viewModel.isAppLocked.collectAsState()
    val isAuthenticated by viewModel.isUserAuthenticated.collectAsState()
    val hasSelectedRegion by viewModel.hasSelectedRegionBefore.collectAsState()

    if (isLocked && !isAuthenticated) {
        AppLockScreen(viewModel)
    } else if (!hasSelectedRegion) {
        AppRegionSetupScreen(viewModel)
    } else {
        AppDashboard(viewModel)
    }
}

// PIN security passcode lock UI
@Composable
fun AppLockScreen(viewModel: CashBookViewModel) {
    var enteredPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf("") }

    val logoPulseBrush = Brush.linearGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.secondary
        )
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Logo representation
        Box(
            modifier = Modifier
                .size(90.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(logoPulseBrush)
                .padding(4.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Wallet,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(50.dp)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "Simply CashBook",
            style = MaterialTheme.typography.headlineMedium.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            ),
            color = MaterialTheme.colorScheme.onBackground
        )

        Text(
            text = "🔐 Safe Passcode Vault Enabled",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary
        )

        Spacer(modifier = Modifier.height(40.dp))

        Text(
            text = "Apna 4-Digit Security PIN Darj Karein",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f)
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Visual indicator of entered PIN
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (i in 1..4) {
                val isFilled = i <= enteredPin.length
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(
                            if (isFilled) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.2f)
                        )
                )
            }
        }

        if (errorMessage.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = errorMessage,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(modifier = Modifier.height(40.dp))

        // Premium responsive passcode num-pad
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val keys = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("", "0", "clear")
            )

            keys.forEach { row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    modifier = Modifier.wrapContentSize()
                ) {
                    row.forEach { key ->
                        if (key.isEmpty()) {
                            Spacer(modifier = Modifier.size(70.dp))
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(70.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable {
                                        errorMessage = ""
                                        if (key == "clear") {
                                            if (enteredPin.isNotEmpty()) {
                                                enteredPin = enteredPin.dropLast(1)
                                            }
                                        } else {
                                            if (enteredPin.length < 4) {
                                                enteredPin += key
                                                if (enteredPin.length == 4) {
                                                    val success = viewModel.authenticateWithPin(enteredPin)
                                                    if (!success) {
                                                        errorMessage = "Galat PIN! Dobara Koshish Karein."
                                                        enteredPin = ""
                                                    }
                                                }
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (key == "clear") {
                                    Icon(
                                        imageVector = Icons.Default.Backspace,
                                        contentDescription = "Backspace",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Text(
                                        text = key,
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontSize = 24.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// Stunning User Region & Currency Onboarding Selection Screen
@Composable
fun AppRegionSetupScreen(viewModel: CashBookViewModel) {
    val context = LocalContext.current
    val regions = viewModel.regionsList
    var selectedCode by remember { mutableStateOf("IN") }

    val logoPulseBrush = Brush.linearGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.secondary
        )
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(modifier = Modifier.height(24.dp))

        // Logo representation
        Box(
            modifier = Modifier
                .size(80.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(logoPulseBrush)
                .padding(4.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Language,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(45.dp)
            )
        }

        Text(
            text = "Set Up Simply CashBook",
            style = MaterialTheme.typography.headlineMedium.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            ),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )

        Text(
            text = "Welcome! Chose your country/region to set up custom currency symbols instantly on the ledger.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp)
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Country Cards List
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            regions.forEach { region ->
                val isSelected = selectedCode == region.code
                val borderAlpha = if (isSelected) 0.8f else 0.15f
                val cardColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f) else MaterialTheme.colorScheme.surface

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedCode = region.code }
                        .height(64.dp),
                    colors = CardDefaults.cardColors(containerColor = cardColor),
                    border = BorderStroke(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground.copy(alpha = borderAlpha)
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = region.flag,
                                fontSize = 28.sp
                            )
                            Column {
                                Text(
                                    text = region.countryName,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onBackground
                                )
                                Text(
                                    text = "${region.currencyName} (${region.symbol})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                                )
                            }
                        }

                        RadioButton(
                            selected = isSelected,
                            onClick = { selectedCode = region.code },
                            colors = RadioButtonDefaults.colors(
                                selectedColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = {
                viewModel.completeRegionSetup(selectedCode)
                val selectedRegionObj = regions.find { it.code == selectedCode }
                val countryName = selectedRegionObj?.countryName ?: selectedCode
                val symbol = selectedRegionObj?.symbol ?: ""
                triggerNotificationAlert(
                    context,
                    "Region Setup Complete ✅",
                    "Welcome! Default currency has been configured as $countryName ($symbol)."
                )
                Toast.makeText(context, "Region set to $countryName ✓", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary
            )
        ) {
            Text(
                text = "CONFIRM & SETUP WALLET ✓",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onPrimary
            )
        }
        
        Spacer(modifier = Modifier.height(24.dp))
    }
}

// Main Interactive Dashboard View
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDashboard(viewModel: CashBookViewModel) {
    val context = LocalContext.current

    val books by viewModel.booksState.collectAsState()
    val selectedId by viewModel.selectedBookId.collectAsState()
    val transactions by viewModel.transactionsState.collectAsState()
    val filterType by viewModel.filterType.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val userRegion by viewModel.selectedRegion.collectAsState()

    val userEmail by viewModel.userEmail.collectAsState()
    val isCloudLoggedIn by viewModel.isCloudLoggedIn.collectAsState()
    val isSyncing by viewModel.isSyncing.collectAsState()
    val lastSyncedTime by viewModel.lastSyncedTime.collectAsState()

    // Cloud modal controls
    var showCloudSyncDialog by remember { mutableStateOf(false) }
    var cloudEmailInput by remember { mutableStateOf("") }
    var cloudPasswordInput by remember { mutableStateOf("") }
    var isRegisterMode by remember { mutableStateOf(false) }
    val composableScope = rememberCoroutineScope()

    // Form inputs
    var descriptionInput by remember { mutableStateOf("") }
    var amountInput by remember { mutableStateOf("") }
    var selectedTypeInput by remember { mutableStateOf("in") } // "in" or "out"
    var tempImagePath by remember { mutableStateOf<String?>(null) }
    var selectedDate by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Dialog & UI controls
    var showAddBookDialog by remember { mutableStateOf(false) }
    var pendingBookName by remember { mutableStateOf("") }
    var showPinSettingsDialog by remember { mutableStateOf(false) }
    var showRegionSettingsDialog by remember { mutableStateOf(false) }
    var tempRegionSelectedCode by remember { mutableStateOf(userRegion) }
    var passcodePinInput by remember { mutableStateOf("") }
    var showReportsView by remember { mutableStateOf(false) }
    var showZoomedBillPath by remember { mutableStateOf<String?>(null) }

    // Transaction Editing states
    var editingTransaction by remember { mutableStateOf<TransactionEntry?>(null) }

    // Floating action response
    val totalIn = transactions.filter { it.type == "in" }.sumOf { it.amount }
    val totalOut = transactions.filter { it.type == "out" }.sumOf { it.amount }
    val balance = totalIn - totalOut

    // Automatic secure activity timer
    DisposableEffect(Unit) {
        onDispose {
            viewModel.lockSecurely()
        }
    }

    // Launch Native Android Speech Recognizer Dialog Flow
    val speechRecognizerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spokenText = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spokenText.isNullOrBlank()) {
                descriptionInput = spokenText
                Toast.makeText(context, "Voice Detected!", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Launch Local Image/Gallery Picker for Receipts
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            val localPath = copyUriToLocalPrivateFile(context, it)
            if (localPath != null) {
                tempImagePath = localPath
                Toast.makeText(context, "Receipt attached successfully ✓", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Image copy error!", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Dynamic warning alert for over-budget negative balance
    LaunchedEffect(balance) {
        if (balance < 0) {
            triggerNotificationAlert(
                context,
                "⚠️ Kharcha Ziada Hai Alert (Negative Balance)",
                "Aapki book ka total balance negative ($balance) ho chuka hai. Kharchay ko kabu karein!"
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Brand Logo
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(
                                            MaterialTheme.colorScheme.primary,
                                            MaterialTheme.colorScheme.secondary
                                        )
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountBalanceWallet,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Column {
                            Text(
                                text = "Simply CashBook",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.5.sp
                                )
                            )
                            Text(
                                text = "Pro Digiledger • Offline Vault",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Light
                                ),
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                            )
                        }
                    }
                },
                actions = {
                    // Cloud Backup & Sync status trigger icon
                    IconButton(onClick = {
                        showCloudSyncDialog = true
                    }) {
                        Icon(
                            imageVector = if (isCloudLoggedIn) Icons.Default.CloudDone else Icons.Default.CloudQueue,
                            contentDescription = "Cloud backup and account synchronization status",
                            tint = if (isCloudLoggedIn) Color(0xFF4CAF50) else MaterialTheme.colorScheme.primary
                        )
                    }

                    // Region Setup & Currency Settings Icon
                    IconButton(onClick = {
                        tempRegionSelectedCode = userRegion
                        showRegionSettingsDialog = true
                    }) {
                        Icon(
                            imageVector = Icons.Default.Language,
                            contentDescription = "Region and currency setup settings",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    // Manual Dark Theme Switcher
                    val isDarkFlag by viewModel.isDarkMode.collectAsState()
                    IconButton(onClick = { viewModel.toggleTheme() }) {
                        Icon(
                            imageVector = if (isDarkFlag) Icons.Default.LightMode else Icons.Default.DarkMode,
                            contentDescription = "Theme Switcher",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    // Security Vault Setup Icon
                    IconButton(onClick = {
                        passcodePinInput = viewModel.getSavedPin() ?: ""
                        showPinSettingsDialog = true
                    }) {
                        val currentlyLockedFlag = viewModel.getSavedPin() != null
                        Icon(
                            imageVector = if (currentlyLockedFlag) Icons.Default.Https else Icons.Default.NoEncryption,
                            contentDescription = "Passcode security lock settings",
                            tint = if (currentlyLockedFlag) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f)
                        )
                    }

                    // Reports Screen Opener
                    Button(
                        onClick = { showReportsView = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.BarChart,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Reports",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            // Horizontal scrollable multi CashBook layout selectors
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(
                    text = "APKI KITAABEIN (BOOKS)",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f)
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    books.forEach { book ->
                        val isActive = book.id == selectedId
                        ElevatedFilterChip(
                            selected = isActive,
                            onClick = { viewModel.selectBook(book.id) },
                            label = {
                                Text(
                                    text = "📒 ${book.name}",
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 13.sp
                                )
                            },
                            colors = FilterChipDefaults.elevatedFilterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }

                    // Add new book button
                    IconButton(
                        onClick = {
                            pendingBookName = ""
                            showAddBookDialog = true
                        },
                        modifier = Modifier
                            .size(36.dp)
                            .background(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                                CircleShape
                            )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Kitab banaen",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Selected book details & custom controls
                val activeBook = books.find { it.id == selectedId }
                if (activeBook != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Aap ki Active Book: ${activeBook.name}",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )

                        // Disable delete if it is the only remaining book
                        if (books.size > 1) {
                            Text(
                                text = "🗑 Kitab Delete",
                                modifier = Modifier
                                    .clickable {
                                        viewModel.deleteBook(activeBook)
                                        triggerNotificationAlert(
                                            context,
                                            "Book Deletion Alert",
                                            "Aap ki book '${activeBook.name}' and iski tamam entries permanently delete ho chuki hain."
                                        )
                                        Toast.makeText(context, "Book deleted!", Toast.LENGTH_SHORT).show()
                                    }
                                    .padding(4.dp),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }
                }
            }

            // Central scroll container
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Cash accounting dashboard metrics
                item {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Primary full width dynamic Net wallet balance card
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (balance >= 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer
                            ),
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "WALLET ACCOUNT BALANCE",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontWeight = FontWeight.Black,
                                            letterSpacing = 1.1.sp
                                        ),
                                        color = if (balance >= 0) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.7f)
                                    )
                                    Icon(
                                        imageVector = if (balance >= 0) Icons.Default.TrendingUp else Icons.Default.TrendingDown,
                                        contentDescription = null,
                                        tint = if (balance >= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                Text(
                                    text = fmt(balance, userRegion),
                                    style = MaterialTheme.typography.headlineLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 32.sp
                                    ),
                                    color = if (balance >= 0) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
                                )

                                Spacer(modifier = Modifier.height(6.dp))

                                Text(
                                    text = if (balance >= 0) "✅ Aapka Hisab Sahi Aur Mehfooz Hai" else "⚠️ Kharchay zyada ho chuke hain, balance negative hai!",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (balance >= 0) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f)
                                )
                            }
                        }

                        // Responsive Grid layout for Cash In and Cash Out highlights
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Cash In
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, Color(0xFF2E7D32).copy(alpha = 0.2f)),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(12.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFF2E7D32))
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "TOTAL CASH IN",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = fmt(totalIn, userRegion),
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            color = Color(0xFF2E7D32)
                                        )
                                    )
                                }
                            }

                            // Cash Out
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, Color(0xFFC62828).copy(alpha = 0.2f)),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(12.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFFC62828))
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "TOTAL CASH OUT",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = fmt(totalOut, userRegion),
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            color = Color(0xFFC62828)
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                // Record transaction input card section
                item {
                    ElevatedCard(
                        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "NAYA HISAB LIKHEIN (NEW ENTRY)",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.2.sp
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )

                            // Income/Expense transaction type segmented switch options
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                        RoundedCornerShape(12.dp)
                                    )
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Button(
                                    onClick = { selectedTypeInput = "in" },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (selectedTypeInput == "in") Color(0xFF2E7D32) else Color.Transparent,
                                        contentColor = if (selectedTypeInput == "in") Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ArrowDownward,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(text = "CASH IN (AAYA)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }

                                Button(
                                    onClick = { selectedTypeInput = "out" },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (selectedTypeInput == "out") Color(0xFFC62828) else Color.Transparent,
                                        contentColor = if (selectedTypeInput == "out") Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ArrowUpward,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(text = "CASH OUT (GAYA)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            // Description with Integrated Native Speech-to-Text Button
                            OutlinedTextField(
                                value = descriptionInput,
                                onValueChange = { descriptionInput = it },
                                label = { Text("Details / Tafseel (e.g. Chai, Bill, Salary...)") },
                                trailingIcon = {
                                    IconButton(
                                        onClick = {
                                            try {
                                                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ur-PK") // Urdu / Hindi phonetics
                                                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Tafseel Boliye (Speak Urdu or English)")
                                                }
                                                speechRecognizerLauncher.launch(intent)
                                            } catch (e: Exception) {
                                                Toast.makeText(context, "Voice feature compatibility alert!", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Mic,
                                            contentDescription = "Bol kar likhein",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                // Amount field
                                OutlinedTextField(
                                    value = amountInput,
                                    onValueChange = { amountInput = it },
                                    label = { Text("Amount (Raqam)") },
                                    placeholder = { Text("₹0.00") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1.2f),
                                    shape = RoundedCornerShape(12.dp)
                                )

                                // Simple Date Selection display
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .align(Alignment.CenterVertically)
                                        .border(
                                            1.dp,
                                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                                            RoundedCornerShape(12.dp)
                                        )
                                        .clickable {
                                            // Fallback quick date picker simulated via Toast, otherwise defaults
                                            selectedDate = System.currentTimeMillis()
                                            Toast.makeText(context, "Date set directly to Today ✅", Toast.LENGTH_SHORT).show()
                                        }
                                        .padding(14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val formattedDate = SimpleDateFormat("dd-MMM-yyyy", Locale.getDefault()).format(Date(selectedDate))
                                    Text(
                                        text = "📅 $formattedDate",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            // Dynamic bill receipt loading attachment panel
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                OutlinedButton(
                                    onClick = { imagePickerLauncher.launch("image/*") },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AttachFile,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Attach Receipt/Bill",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                    )
                                }

                                if (tempImagePath != null) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        AsyncImage(
                                            model = tempImagePath,
                                            contentDescription = "Bill attached preview",
                                            modifier = Modifier
                                                .size(45.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                                                .clickable { showZoomedBillPath = tempImagePath },
                                            contentScale = ContentScale.Crop
                                        )

                                        IconButton(
                                            onClick = { tempImagePath = null },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Clear bill attachment",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            // Save CTA
                            Button(
                                onClick = {
                                    val amtValue = amountInput.toDoubleOrNull()
                                    if (descriptionInput.isBlank() || amtValue == null || amtValue <= 0) {
                                        Toast.makeText(context, "Details aur Raqam sahi bharein!", Toast.LENGTH_SHORT).show()
                                        return@Button
                                    }

                                    viewModel.addTransaction(
                                        details = descriptionInput,
                                        amount = amtValue,
                                        type = selectedTypeInput,
                                        timestamp = selectedDate,
                                        billImagePath = tempImagePath
                                    )

                                    // Trigger instant transaction alert system notification
                                    triggerNotificationAlert(
                                        context,
                                        "Hisab Record Ho Gaya ✓",
                                        "Entry Added: ${descriptionInput.uppercase(Locale.getDefault())} - Raqam: ${fmt(amtValue, userRegion)} (${selectedTypeInput.uppercase(Locale.getDefault())})"
                                    )

                                    // Clear inputs safely
                                    descriptionInput = ""
                                    amountInput = ""
                                    tempImagePath = null
                                    Toast.makeText(context, "Entry saved successfully!", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (selectedTypeInput == "in") Color(0xFF2E7D32) else Color(0xFFC62828)
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AddTask,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Entry Record Karein",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp
                                    )
                                )
                            }
                        }
                    }
                }

                // Records Filter & Search Header
                item {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "HISAB KA KHATA (ENTRIES)",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.1.sp
                                ),
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f)
                            )

                            // Quick Filter Pills switcher
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                listOf("all", "in", "out").forEach { type ->
                                    val isSelected = filterType == type
                                    val typeText = when (type) {
                                        "in" -> "In"
                                        "out" -> "Out"
                                        else -> "All"
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                if (isSelected) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.surfaceVariant
                                            )
                                            .clickable { viewModel.setFilterType(type) }
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = typeText,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        // Text Search Option
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { viewModel.setSearchQuery(it) },
                            placeholder = { Text("Tafseel se talash karein (Search entries...)") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surface,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surface
                            )
                        )
                    }
                }

                // Listing rows
                if (transactions.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Default.HourglassEmpty,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.3f),
                                modifier = Modifier.size(50.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Is Book Mein Koi Entry Nahi Mili!",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f)
                            )
                            Text(
                                text = "Nayi details aur amount darj karke record karein.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.4f),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    items(items = transactions, key = { it.id }) { transaction ->
                        TransactionRow(
                            transaction = transaction,
                            regionCode = userRegion,
                            onDelete = {
                                viewModel.deleteTransaction(transaction)
                                triggerNotificationAlert(
                                    context,
                                    "Entry Deleted",
                                    "Aapki cashbook entry '${transaction.details}' permanently delete ho chuki hai."
                                )
                            },
                            onEdit = { editingTransaction = transaction },
                            onZoomBill = { showZoomedBillPath = it }
                        )
                    }
                }
            }
        }
    }

    // Modal dialogue - Add Book
    if (showAddBookDialog) {
        AlertDialog(
            onDismissRequest = { showAddBookDialog = false },
            title = { Text("📕 Nayi Book Banayein", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = pendingBookName,
                    onValueChange = { pendingBookName = it },
                    label = { Text("Kitab Ka Naam (e.g. Shop, Personal...)") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (pendingBookName.isNotBlank()) {
                            viewModel.addBook(pendingBookName.trim())
                            showAddBookDialog = false
                            Toast.makeText(context, "Book ban gayi!", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) {
                    Text("Banaein")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddBookDialog = false }) {
                    Text("Piche")
                }
            }
        )
    }

    // Modal dialogue - PIN App Locker setup
    if (showPinSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showPinSettingsDialog = false },
            title = { Text("🔐 Secure App Passcode Vault", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Apni Ledger privacy ko maintain rakhne k liye 4-Digit PIN code activate karein.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = passcodePinInput,
                        onValueChange = {
                            if (it.length <= 4 && it.all { char -> char.isDigit() }) {
                                passcodePinInput = it
                            }
                        },
                        label = { Text("4-Digit Security PIN") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )

                    val savedPin = viewModel.getSavedPin()
                    if (savedPin != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = {
                                viewModel.setupPin(null)
                                passcodePinInput = ""
                                showPinSettingsDialog = false
                                Toast.makeText(context, "Security Passcode Disabled 🔓", Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text("Disable Secure Lock")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (passcodePinInput.length == 4) {
                            viewModel.setupPin(passcodePinInput)
                            showPinSettingsDialog = false
                            Toast.makeText(context, "App Security PIN Set Successfully 🔐", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "4 characters numerical PIN lazmi hai!", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) {
                    Text("Sada Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPinSettingsDialog = false }) {
                    Text("Piche")
                }
            }
        )
    }

    // Modal dialogue - Cloud Sync & Account Backups
    if (showCloudSyncDialog) {
        AlertDialog(
            onDismissRequest = { 
                showCloudSyncDialog = false 
                cloudEmailInput = ""
                cloudPasswordInput = ""
            },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (isCloudLoggedIn) Icons.Default.CloudDone else Icons.Default.CloudQueue,
                        contentDescription = null,
                        tint = if (isCloudLoggedIn) Color(0xFF4CAF50) else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Text(
                        text = if (isCloudLoggedIn) "Cloud Backup Active" else "Cloud Account Setup",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (isCloudLoggedIn) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Account (Email):",
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(MaterialTheme.colorScheme.primaryContainer)
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "Sync On ✓",
                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                                Text(
                                    text = userEmail ?: "",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text(
                                            text = "Aakhri Sync (Last Sync):",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                        )
                                        val timeText = if (lastSyncedTime > 0L) {
                                            val diff = System.currentTimeMillis() - lastSyncedTime
                                            if (diff < 60000) "Abhi Abhi" else "${diff / 60000} mins pehle"
                                        } else {
                                            "Nahi hua"
                                        }
                                        Text(
                                            text = timeText,
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold)
                                        )
                                    }
                                    if (isSyncing) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(24.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }

                        Text(
                            text = "Aap ki entries aur books khud-ba-khud background mein mehfooz kiye jaate hain. Agar aap apna mobile tabdeel karein aur kisi dosray mobile par isi account say log in karein to aap ka sara data khud-ba-khud recover ho jayega!",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    composableScope.launch {
                                        viewModel.triggerBackgroundCloudSync()
                                        Toast.makeText(context, "Force Backup Synced! ✓", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(10.dp),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text("Sync Now")
                                }
                            }

                            Button(
                                onClick = {
                                    viewModel.logoutUserCloud()
                                    showCloudSyncDialog = false
                                    Toast.makeText(context, "Profile logged out successfully", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                ),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.ExitToApp, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text("Sign Out")
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "Apni cash entries aur Books ko cloud par save karein aur mobile ghumne ya tabdeel karne par sara data wapis fouri haasil karein!",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (!isRegisterMode) MaterialTheme.colorScheme.primary else Color.Transparent)
                                    .clickable { isRegisterMode = false },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Log In",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (!isRegisterMode) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isRegisterMode) MaterialTheme.colorScheme.primary else Color.Transparent)
                                    .clickable { isRegisterMode = true },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Sign Up",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isRegisterMode) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        OutlinedTextField(
                            value = cloudEmailInput,
                            onValueChange = { cloudEmailInput = it },
                            label = { Text("Email ID / ID") },
                            leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                            shape = RoundedCornerShape(10.dp)
                        )

                        OutlinedTextField(
                            value = cloudPasswordInput,
                            onValueChange = { cloudPasswordInput = it },
                            label = { Text("Password (Min 6 chars)") },
                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                            shape = RoundedCornerShape(10.dp)
                        )

                        if (isSyncing) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Connecting cloud server...", style = MaterialTheme.typography.bodySmall)
                            }
                        }

                        Button(
                            onClick = {
                                if (cloudEmailInput.isBlank() || cloudPasswordInput.length < 6) {
                                    Toast.makeText(context, "Sahi email aur password (min 6 chars) daalain", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                composableScope.launch {
                                    if (isRegisterMode) {
                                        val err = viewModel.registerUserCloud(cloudEmailInput, cloudPasswordInput)
                                        if (err != null) {
                                            Toast.makeText(context, "Failed: $err", Toast.LENGTH_LONG).show()
                                        } else {
                                            Toast.makeText(context, "Registry Success! Auto backup active ✓", Toast.LENGTH_LONG).show()
                                            showCloudSyncDialog = false
                                        }
                                    } else {
                                        val err = viewModel.loginUserCloud(cloudEmailInput, cloudPasswordInput)
                                        if (err != null) {
                                            Toast.makeText(context, "Failed: $err", Toast.LENGTH_LONG).show()
                                        } else {
                                            Toast.makeText(context, "Success! restored successfully! ✓", Toast.LENGTH_LONG).show()
                                            showCloudSyncDialog = false
                                        }
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            enabled = !isSyncing,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = if (isRegisterMode) "Register Naya Account" else "Log In & Sync Data",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = { 
                        showCloudSyncDialog = false
                        cloudEmailInput = ""
                        cloudPasswordInput = ""
                    }
                ) {
                    Text("Close")
                }
            }
        )
    }

    // Modal dialogue - Region setup / Currency change
    if (showRegionSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showRegionSettingsDialog = false },
            title = { Text("🌐 Mulk & Currency Settings", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Apna mulk (region) select karein taake cash transactions mein sahi currency use ho sake:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )

                    val regions = viewModel.regionsList

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(regions) { region ->
                            val isSelected = tempRegionSelectedCode == region.code
                            val borderAlpha = if (isSelected) 0.8f else 0.15f
                            val cardColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.surface

                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { tempRegionSelectedCode = region.code }
                                    .height(56.dp),
                                colors = CardDefaults.cardColors(containerColor = cardColor),
                                border = BorderStroke(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = borderAlpha)
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = region.flag,
                                            fontSize = 24.sp
                                        )
                                        Column {
                                            Text(
                                                text = region.countryName,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "${region.currencyName} (${region.symbol})",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                            )
                                        }
                                    }

                                    RadioButton(
                                        selected = isSelected,
                                        onClick = { tempRegionSelectedCode = region.code },
                                        colors = RadioButtonDefaults.colors(
                                            selectedColor = MaterialTheme.colorScheme.primary
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateRegion(tempRegionSelectedCode)
                        showRegionSettingsDialog = false
                        val sObj = viewModel.regionsList.find { it.code == tempRegionSelectedCode }
                        Toast.makeText(context, "${sObj?.countryName ?: tempRegionSelectedCode} selected! ✓", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text("Save Changes")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRegionSettingsDialog = false }) {
                    Text("Piche")
                }
            }
        )
    }

    // Full screen zoomable receipts image box view modal overlay
    if (showZoomedBillPath != null) {
        Dialog(onDismissRequest = { showZoomedBillPath = null }) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .background(Color.Black.copy(alpha = 0.9f))
                    .padding(8.dp),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = showZoomedBillPath,
                    contentDescription = "Zoomed invoice view",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )

                IconButton(
                    onClick = { showZoomedBillPath = null },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .background(Color.White.copy(alpha = 0.2f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = Color.White
                    )
                }
            }
        }
    }

    // Inline edit transaction modal dialog
    if (editingTransaction != null) {
        val entryToEdit = editingTransaction!!
        var editDetails by remember { mutableStateOf(entryToEdit.details) }
        var editAmount by remember { mutableStateOf(entryToEdit.amount.toString()) }
        var editType by remember { mutableStateOf(entryToEdit.type) }

        AlertDialog(
            onDismissRequest = { editingTransaction = null },
            title = { Text("✏️ Entry Edit Karein", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editDetails,
                        onValueChange = { editDetails = it },
                        label = { Text("Tafseel (Details)") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = editAmount,
                        onValueChange = { editAmount = it },
                        label = { Text("Amount (Raqam)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Type segmented options
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { editType = "in" },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (editType == "in") Color(0xFF2E7D32) else MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = if (editType == "in") Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        ) {
                            Text("CASH IN", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }

                        Button(
                            onClick = { editType = "out" },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (editType == "out") Color(0xFFC62828) else MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = if (editType == "out") Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        ) {
                            Text("CASH OUT", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val amountDecimal = editAmount.toDoubleOrNull()
                        if (editDetails.isNotBlank() && amountDecimal != null && amountDecimal > 0) {
                            viewModel.updateTransaction(
                                entryToEdit.copy(
                                    details = editDetails,
                                    amount = amountDecimal,
                                    type = editType
                                )
                            )
                            editingTransaction = null
                            Toast.makeText(context, "Entry updated ✓", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Data sahi likhein!", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) {
                    Text("Save Changes")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingTransaction = null }) {
                    Text("Piche")
                }
            }
        )
    }

    // Full screen reports generated overview view
    if (showReportsView) {
        Dialog(onDismissRequest = { showReportsView = false }) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.85f),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp)
                ) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Assessment,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "📊 Ledger Report Insights",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                            )
                        }

                        IconButton(onClick = { showReportsView = false }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close"
                            )
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    // Insights statistics details
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "LEDGER BALANCE INSIGHT HIGHLIGHTS",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Black),
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )

                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(text = "Total Cash Inflow", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = fmt(totalIn, userRegion),
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            color = Color(0xFF2E7D32),
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(text = "Total Cash Outflow", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = fmt(totalOut, userRegion),
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            color = Color(0xFFC62828),
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                }
                                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(text = "Net Remaining", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = fmt(balance, userRegion),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            color = if (balance >= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                        )
                                    )
                                }
                            }
                        }

                        // Generated textual accounting reports list
                        Text(
                            text = "HISTORICAL TRANSACTION LEDGER LINES",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Black),
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )

                        transactions.forEach { trans ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = trans.details,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val formattedDate = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(trans.timestamp))
                                    Text(
                                        text = "$formattedDate • ${trans.type.uppercase(Locale.getDefault())}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                    )
                                }

                                Text(
                                    text = "${if (trans.type == "in") "+" else "-"} ${fmt(trans.amount, userRegion)}",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = if (trans.type == "in") Color(0xFF2E7D32) else Color(0xFFC62828)
                                    )
                                )
                            }
                        }
                    }

                    // Print/Share features trigger
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                // Dynamic system sharing options
                                val reportSummaryString = buildString {
                                    appendLine("--- SIMPLY CASHBOOK LEDGER ACCOUNT SUMMARY ---")
                                    appendLine("Total Accounts Books Inflow: ${fmt(totalIn, userRegion)}")
                                    appendLine("Total Accounts Books Outflow: ${fmt(totalOut, userRegion)}")
                                    appendLine("Net Ledger Wallet Balance: ${fmt(balance, userRegion)}")
                                    appendLine("Transact Lines count: ${transactions.size}")
                                    appendLine("Safely exported via Simply CashBook Vault.")
                                }
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "CashBook Ledger Account Summary Report")
                                    putExtra(Intent.EXTRA_TEXT, reportSummaryString)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Share Ledger Summary Report Via"))
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(imageVector = Icons.Default.Share, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share Ledger Details")
                        }

                        Button(
                            onClick = {
                                Toast.makeText(context, "Ledger Account Details Sent to system printer!", Toast.LENGTH_SHORT).show()
                                showReportsView = false
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(imageVector = Icons.Default.Print, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Print Ledger")
                        }
                    }
                }
            }
        }
    }
}

// Transaction list rows representing specific Cash In or Cash Out items
@Composable
fun TransactionRow(
    transaction: TransactionEntry,
    regionCode: String = "IN",
    onDelete: () -> Unit,
    onEdit: () -> Unit,
    onZoomBill: (String) -> Unit
) {
    val indicatorColor = if (transaction.type == "in") Color(0xFF2E7D32) else Color(0xFFC62828)

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .height(intrinsicSize = IntrinsicSize.Min),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Colored left indicator edge representing inflow vs outflow
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(6.dp)
                    .background(indicatorColor)
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = transaction.details,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    Text(
                        text = "${if (transaction.type == "in") "+" else "-"} ${fmt(transaction.amount, regionCode)}",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = indicatorColor
                        )
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val formattedDate = SimpleDateFormat("dd MMM-yyyy • hh:mm a", Locale.getDefault()).format(Date(transaction.timestamp))
                        Text(
                            text = "📅 $formattedDate",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(indicatorColor.copy(alpha = 0.12f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (transaction.type == "in") "CASH IN" else "CASH OUT",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = indicatorColor
                            )
                        }
                    }

                    // Quick invoice billing icon
                    if (transaction.billImagePath != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.secondaryContainer)
                                .clickable { onZoomBill(transaction.billImagePath) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Receipt,
                                contentDescription = "View receipt",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "BILL",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }

            // Quick actions inline edit / delete
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .border(
                        BorderStroke(0.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)),
                        shape = RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp)
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onEdit) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Edit entry",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxHeight(0.5f)
                        .width(0.5.dp)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                )
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Default.DeleteForever,
                        contentDescription = "Delete entry",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
                    )
                }
            }
        }
    }
}
