package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import android.net.Uri
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.Receipt
import com.example.data.AIReminder
import com.example.ui.ReceiptViewModel
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    private val viewModel: ReceiptViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                // Request Notification Permissions for Android 13+
                NotificationPermissionRequest()

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    SnapVaultApp(viewModel = viewModel)
                }
            }
        }
    }
}

@Composable
fun NotificationPermissionRequest() {
    val context = LocalContext.current
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val launcher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission(),
            onResult = { isGranted ->
                if (!isGranted) {
                    Toast.makeText(context, "System Alerts need notification permissions to display native reminders.", Toast.LENGTH_LONG).show()
                }
            }
        )
        LaunchedEffect(Unit) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

// Interactive Mock Receipt Templates for canvas rendering
data class MockReceiptTemplate(
    val id: String,
    val title: String,
    val cost: String,
    val description: String,
    val bodyText: String, // Explicit parameters for OCR scanning 
    val color: Color
)

val mockTemplates = listOf(
    MockReceiptTemplate(
        id = "yt_premium",
        title = "YouTube Premium",
        cost = "$11.99 USD",
        description = "Digital Annual Subscription Renewal",
        bodyText = "GOOGLE *YOUTUBE PREMIUM. Subscription Service Invoice ID YT-900A921. Value: $11.99 USD due on yearly recurrence terms. Expiry and renewal term cycles automatically configure 1 year from purchase_date. Support contact: premium-support@google.com.",
        color = Color(0xFFFF4D4D)
    ),
    MockReceiptTemplate(
        id = "keyboard_warn",
        title = "Star Tech Warranty",
        cost = "4,500 BDT",
        description = "Gaming Mechanical Keyboard Receipt",
        bodyText = "STAR TECH LTD. POS Invoice ID ST-8800192. Mechanical Gaming Keyboard. Pricing amount 4500 BDT. Serial Code: SN-90221B-88. Purchase Date: 2026-05-25. Includes 2 Years of physical warranty covering device failure switches.",
        color = Color(0xFF00FFCC)
    ),
    MockReceiptTemplate(
        id = "nagad_wasa",
        title = "Nagad Bill Proof",
        cost = "1,850 BDT",
        description = "WASA Water Payment Screenshot",
        bodyText = "bKash/Nagad Payment Success Ledger. Biller Name: DHAKA WASA WATER CORP. Total utility bill rate 1850 BDT. Receipt Reference Token: NG-9088192A. Status of Transaction: SUCCESS. Date: 2026-05-18. General utility transaction proof.",
        color = Color(0xFFFF8C00)
    ),
    MockReceiptTemplate(
        id = "icloud_storage",
        title = "iCloud+ Monthly",
        cost = "$2.99 USD",
        description = "Apple iCloud+ Storage Subscription",
        bodyText = "APPLE APP STORE SERVICES. iCloud+ 200GB Cloud Storage subscription. Order billing total: $2.9 USD. Expiration term renewal interval: 30 days monthly. Transaction Invoice ref: AP-99221X.",
        color = Color(0xFF00BFFF)
    )
)

@OptIn(ExperimentalAnimationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SnapVaultApp(viewModel: ReceiptViewModel) {
    val allReceipts by viewModel.allReceipts.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val isShowingAd by viewModel.isShowingAd.collectAsStateWithLifecycle()
    val isPremium by viewModel.isPremium.collectAsStateWithLifecycle()

    var activeTab by remember { mutableStateOf("Vault") } // Tabs: "Vault", "Scanner", "AI Reminders"
    var selectedCategoryFilter by remember { mutableStateOf("All") }
    var selectedTemplateForOcr by remember { mutableStateOf(mockTemplates.first()) }
    var customBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showVoiceSheet by remember { mutableStateOf(false) }
    
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = "Vault Safe",
                                tint = NeonGold,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "VocaMind AI",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextLight,
                                fontFamily = FontFamily.SansSerif
                            )
                        }
                        Text(
                            text = "Serverless Anti-Loss local receipts repository",
                            fontSize = 11.sp,
                            color = TextGray
                        )
                    }

                    // Premium Reset Indicator & Badge
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (BuildConfig.DEBUG) IconButton(
                            onClick = { viewModel.debugResetPremium() },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Reset Premium Logic for testing",
                                tint = TextGray,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isPremium) NeonGold.copy(alpha = 0.2f) else SlateGrey)
                                .border(1.dp, if (isPremium) NeonGold else TextGray, RoundedCornerShape(12.dp))
                                .clickable {
                                    if (!isPremium) {
                                        activeTab = "Scanner" // will show gateway if not premium
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = if (isPremium) "👑 PREMIUM" else "🎟️ COMPLEMENTARY AD TOKEN",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isPremium) SoftGold else TextLight
                            )
                        }
                    }
                }
            },
            bottomBar = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding(),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    NavigationBar(
                        containerColor = SlateGrey,
                        contentColor = TextGray,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        NavigationBarItem(
                            selected = activeTab == "Vault" || activeTab == "Scanner",
                            onClick = { activeTab = "Vault" },
                            icon = { Icon(Icons.Filled.Storage, contentDescription = "Vault Panel") },
                            label = { Text("Categories", fontSize = 11.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = ObsidianDark,
                                selectedTextColor = NeonGold,
                                indicatorColor = NeonGold,
                                unselectedIconColor = TextGray,
                                unselectedTextColor = TextGray
                            )
                        )
                        
                        Spacer(modifier = Modifier.weight(0.3f))
                        
                        NavigationBarItem(
                            selected = activeTab == "AI Reminders",
                            onClick = { activeTab = "AI Reminders" },
                            icon = { Icon(Icons.Filled.NotificationsActive, contentDescription = "AI Reminders Scheduler Panel") },
                            label = { Text("Reminders", fontSize = 11.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = ObsidianDark,
                                selectedTextColor = NeonGold,
                                indicatorColor = NeonGold,
                                unselectedIconColor = TextGray,
                                unselectedTextColor = TextGray
                            )
                        )
                    }

                    // Tucked beautifully and flush into the Bottom Navigation Bar line to avoid covering list details
                    FloatingActionButton(
                        onClick = { showVoiceSheet = true },
                        containerColor = NeonGold,
                        contentColor = ObsidianDark,
                        shape = CircleShape,
                        modifier = Modifier
                            .offset(y = (-6).dp)
                            .size(54.dp)
                            .testTag("ai_voice_assistant_fab")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Mic,
                            contentDescription = "AI Voice Assistant Mic",
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(ObsidianDark)
            ) {
                when (activeTab) {
                    "Vault" -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp)
                        ) {
                            // Search and Quick export section
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { viewModel.onSearchQueryChanged(it) },
                                    placeholder = { Text("Search merchant or category...", fontSize = 14.sp) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("search_input"),
                                    singleLine = true,
                                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search bar", tint = TextGray) },
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = NeonGold,
                                        unfocusedBorderColor = TextGray.copy(alpha = 0.5f),
                                        focusedContainerColor = SlateGrey,
                                        unfocusedContainerColor = SlateGrey,
                                        focusedTextColor = TextLight,
                                        unfocusedTextColor = TextLight,
                                        focusedPlaceholderColor = TextGray,
                                        unfocusedPlaceholderColor = TextGray
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = { keyboardController?.hide() })
                                )

                                Button(
                                    onClick = { viewModel.exportToCSV() },
                                    colors = ButtonDefaults.buttonColors(containerColor = PremiumAccent),
                                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                    modifier = Modifier.testTag("export_button")
                                ) {
                                    Icon(Icons.Filled.FileDownload, contentDescription = "Exporter CSV compiler", tint = ObsidianDark)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Export", color = ObsidianDark, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }

                                Button(
                                    onClick = { activeTab = "Scanner" },
                                    colors = ButtonDefaults.buttonColors(containerColor = NeonGold),
                                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                    modifier = Modifier.testTag("ocr_scan_trigger_button")
                                ) {
                                    Icon(Icons.Filled.QrCodeScanner, contentDescription = "OCR Scanner tool", tint = ObsidianDark)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Scan", color = ObsidianDark, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }

                            // STATS COMPONENT
                            StatsCardSection(allReceipts)

                            // Categories Quick Filter
                            Text(
                                text = "Vault Categories",
                                color = TextLight,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 12.dp, bottom = 6.dp)
                            )
                            
                            val filters = listOf("All", "Digital Subscription", "Physical Warranty", "Proof of Payment")
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                            ) {
                                items(filters) { category ->
                                    val isSelected = selectedCategoryFilter == category
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(if (isSelected) NeonGold else DarkGreyCard)
                                            .border(1.dp, if (isSelected) NeonGold else TextGray.copy(0.3f), RoundedCornerShape(16.dp))
                                            .clickable { selectedCategoryFilter = category }
                                            .padding(horizontal = 14.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = category,
                                            color = if (isSelected) ObsidianDark else TextLight,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }

                            // Receipts list logic
                            val filteredReceipts = remember(allReceipts, selectedCategoryFilter) {
                                if (selectedCategoryFilter == "All") allReceipts
                                else allReceipts.filter { it.category == selectedCategoryFilter }
                            }

                            if (filteredReceipts.isEmpty()) {
                                EmptyStateView(queryActive = searchQuery.isNotEmpty() || selectedCategoryFilter != "All")
                            } else {
                                LazyColumn(
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth().weight(1f)
                                ) {
                                    items(filteredReceipts, key = { it.id }) { receipt ->
                                        ReceiptItemCard(
                                            receipt = receipt,
                                            onDelete = { viewModel.deleteReceipt(receipt) },
                                            onTriggerAlarmTest = { val scheduled = viewModel.scheduleSystemAlarm(receipt); Toast.makeText(context, if (scheduled) "Receipt reminder scheduled." else "No future reminder date to schedule.", Toast.LENGTH_SHORT).show() }
                                        )
                                    }
                                    item {
                                        Spacer(modifier = Modifier.height(110.dp))
                                    }
                                }
                            }
                        }
                    }

                    "Scanner" -> {
                        val hasAccess = viewModel.hasScannerAccess()
                        if (!hasAccess) {
                            MonetizationGatewayScreen(
                                isPremium = isPremium,
                                onLifetimeUnlock = { viewModel.activateLifetimePremium() },
                                onWatchAdRequest = {
                                    viewModel.triggerRewardedAd {}
                                }
                            )
                        } else {
                            ScannerCanvasScreen(
                                selectedTemplate = selectedTemplateForOcr,
                                onTemplateSelected = { selectedTemplateForOcr = it },
                                customBitmap = customBitmap,
                                onCustomBitmapSelected = { customBitmap = it },
                                isScanning = isScanning,
                                onScanTriggered = { bitmap ->
                                    viewModel.scanAndSaveReceipt(bitmap) { success ->
                                        if (success) {
                                            activeTab = "Vault" // dynamic navigation on success
                                            customBitmap = null // clear selected image on success
                                        }
                                    }
                                }
                            )
                        }
                    }
                    "AI Reminders" -> {
                        val hasAccess = viewModel.hasScannerAccess()
                        if (!hasAccess) {
                            MonetizationGatewayScreen(
                                isPremium = isPremium,
                                onLifetimeUnlock = { viewModel.activateLifetimePremium() },
                                onWatchAdRequest = {
                                    viewModel.triggerRewardedAd {}
                                }
                            )
                        } else {
                            AIRemindersScreen(viewModel = viewModel)
                        }
                    }
                }
            }
        }

        if (showVoiceSheet) {
            VoiceAssistantBottomSheet(
                onDismissRequest = { showVoiceSheet = false },
                viewModel = viewModel
            )
        }

        // Overlay Simulated Admob Player
        AnimatedVisibility(
            visible = isShowingAd,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it }
        ) {
            SimulatedAdManagerScreen(
                onAdComplete = { viewModel.completeRewardedAd() },
                onAdCanceled = { viewModel.cancelRewardedAd() }
            )
        }
    }
}

@Composable
fun StatsCardSection(receipts: List<Receipt>) {
    val totalAmountUSD = remember(receipts) {
        val usdTotal = receipts.filter { it.amount.contains("$") }.sumOf {
            it.amount.replace("$", "").trim().toDoubleOrNull() ?: 0.0
        }
        usdTotal
    }
    val totalAmountBDT = remember(receipts) {
        val bdtTotal = receipts.filter { it.amount.lowercase().contains("bdt") }.sumOf {
            it.amount.lowercase().replace("bdt", "").trim().toDoubleOrNull() ?: 0.0
        }
        bdtTotal
    }
    val totalAlertsScheduled = receipts.size

    Card(
        colors = CardDefaults.cardColors(containerColor = SlateGrey),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .border(1.dp, NeonGold.copy(alpha = 0.15f), RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "SYSTEM METRICS & ACCUMULATION SUMMARY",
                color = NeonGold,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Total Offline Valuation", color = TextGray, fontSize = 11.sp)
                    Text(
                        text = "$${String.format("%.2f", totalAmountUSD)} + ${String.format("%.0f", totalAmountBDT)} BDT",
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Black
                    )
                }

                Divider(
                    modifier = Modifier
                        .height(35.dp)
                        .width(1.dp)
                        .align(Alignment.CenterVertically),
                    color = TextGray.copy(alpha = 0.3f)
                )

                Column(horizontalAlignment = Alignment.End) {
                    Text("System Alerts Active", color = TextGray, fontSize = 11.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.NotificationsActive,
                            contentDescription = "Active Notifications alerts",
                            tint = PremiumAccent,
                            modifier = Modifier.size(16.dp).padding(end = 4.dp)
                        )
                        Text(
                            text = "$totalAlertsScheduled Alarms",
                            color = PremiumAccent,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyStateView(queryActive: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = if (queryActive) Icons.Filled.SearchOff else Icons.Outlined.CloudQueue,
            contentDescription = "Vault Empty State",
            tint = TextGray.copy(alpha = 0.5f),
            modifier = Modifier.size(65.dp)
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = if (queryActive) "Refine Search Criteria" else "Your Offline Vault is Empty",
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (queryActive) "No transaction logs matched your tags or amount query." 
                   else "Tap scanner tab to process subscriptions, payment proofs, and warranties instantly.",
            textAlign = TextAlign.Center,
            color = TextGray,
            fontSize = 11.sp
        )
    }
}

@Composable
fun ReceiptItemCard(
    receipt: Receipt,
    onDelete: () -> Unit,
    onTriggerAlarmTest: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, TextGray.copy(alpha = 0.1f), RoundedCornerShape(14.dp)),
        colors = CardDefaults.cardColors(containerColor = DarkGreyCard),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            when (receipt.category) {
                                "Digital Subscription" -> Color(0xFF00BFFF).copy(0.15f)
                                "Physical Warranty" -> Color(0xFF00FFCC).copy(0.15f)
                                else -> Color(0xFFFFCC00).copy(0.15f)
                            }
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = receipt.category.uppercase(),
                        fontWeight = FontWeight.Bold,
                        color = when (receipt.category) {
                            "Digital Subscription" -> Color(0xFF00BFFF)
                            "Physical Warranty" -> Color(0xFF00FFCC)
                            else -> NeonGold
                        },
                        fontSize = 9.sp
                    )
                }

                Row {
                    IconButton(
                        onClick = onTriggerAlarmTest,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.NotificationsActive,
                            contentDescription = "Trigger Device Notification Demo Alert",
                            tint = PremiumAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Delete Receipt Record",
                            tint = SoftCoral,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Merchant & Amount Detail
            Text(
                text = receipt.merchantName,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = Color.White
            )

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = receipt.amount,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Black,
                    color = NeonGold
                )
                
                Text(
                    text = "Bought On: ${receipt.purchaseDate}",
                    fontSize = 11.sp,
                    color = TextGray
                )
            }

            Divider(color = TextGray.copy(alpha = 0.15f), modifier = Modifier.padding(vertical = 12.dp))

            // Footer Details (Expiry Alarm & Serial Info)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.HourglassEmpty,
                        contentDescription = "Expiration / Renewal timeline",
                        tint = SoftCoral,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Expiry/Renew Date: " + receipt.expiryOrRenewalDate,
                        fontWeight = FontWeight.SemiBold,
                        color = TextLight,
                        fontSize = 11.sp
                    )
                }
            }

            if (receipt.metadata.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(ObsidianDark.copy(alpha = 0.3f))
                        .padding(8.dp)
                ) {
                    Text(
                        text = receipt.metadata,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextGray,
                        fontSize = 10.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun MonetizationGatewayScreen(
    isPremium: Boolean,
    onLifetimeUnlock: () -> Unit,
    onWatchAdRequest: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Spacer(modifier = Modifier.height(20.dp))
        Box(
            modifier = Modifier
                .size(75.dp)
                .clip(CircleShape)
                .background(NeonGold.copy(0.1f))
                .border(2.dp, NeonGold, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = "Scanner locked",
                tint = NeonGold,
                modifier = Modifier.size(35.dp)
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        Text(
            text = "Gemini Scanner Encrypted",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
        
        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "VocaMind AI uses deep local Gemini parsing to run secure offline OCR extractions. Support local privacy with our zero-data billing gateways below.",
            textAlign = TextAlign.Center,
            color = TextGray,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 14.dp)
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Card 1: Watch Ad Token
        Card(
            colors = CardDefaults.cardColors(containerColor = SlateGrey),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, TextGray.copy(alpha = 0.2f), RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Ad-Supported Ticket", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(PremiumAccent.copy(alpha = 0.15f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text("FREE RESET DAILY", color = PremiumAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                }
                
                Spacer(modifier = Modifier.height(4.dp))
                
                Text(
                    text = "Watch 1 short AdMob video compilation to earn full 24-Hour Vault scanning tokens immediately.",
                    color = TextGray,
                    fontSize = 11.sp
                )

                Spacer(modifier = Modifier.height(14.dp))

                Button(
                    onClick = onWatchAdRequest,
                    colors = ButtonDefaults.buttonColors(containerColor = PremiumAccent),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Filled.PlayCircleFilled, contentDescription = "Simulate Watching Video Ad", tint = ObsidianDark)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Load Rewarded Video", color = ObsidianDark, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Card 2: Life Premium
        Card(
            colors = CardDefaults.cardColors(containerColor = SlateGrey),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(2.dp, NeonGold, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("👑 Lifetime Premium Ultra", color = NeonGold, fontWeight = FontWeight.Black, fontSize = 14.sp)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(NeonGold.copy(alpha = 0.15f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text("$1.00 USD", color = NeonGold, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "De-encrypt full continuous Local OCR scanner forever with a absolute single lifetime $1.00 dollar backing. Eliminates all daily ad banners fully.",
                    color = TextGray,
                    fontSize = 11.sp
                )

                Spacer(modifier = Modifier.height(14.dp))

                Button(
                    onClick = onLifetimeUnlock,
                    colors = ButtonDefaults.buttonColors(containerColor = NeonGold),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Filled.OfflinePin, contentDescription = "Billing premium button status", tint = ObsidianDark)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Lifetime Unlocking - $1.00", color = ObsidianDark, fontWeight = FontWeight.Black, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
fun ScannerCanvasScreen(
    selectedTemplate: MockReceiptTemplate,
    onTemplateSelected: (MockReceiptTemplate) -> Unit,
    customBitmap: Bitmap?,
    onCustomBitmapSelected: (Bitmap?) -> Unit,
    isScanning: Boolean,
    onScanTriggered: (Bitmap) -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition()
    val scannerProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        )
    )

    var scanMode by remember { mutableStateOf("template") } // "template" or "real_photo"
    val context = LocalContext.current

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val bitmap = loadBitmapFromUri(context, uri)
            onCustomBitmapSelected(bitmap)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "AI Multimodal OCR Scanner",
            style = MaterialTheme.typography.titleLarge,
            color = Color.White,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Parse digital screenshots, subscription renewals, payments, or physical warranties with Gemini AI:",
            color = TextGray,
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 4.dp, horizontal = 8.dp)
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Scan Mode Toggle Selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (scanMode == "template") NeonGold.copy(0.15f) else DarkGreyCard)
                    .border(1.dp, if (scanMode == "template") NeonGold else Color.Transparent, RoundedCornerShape(12.dp))
                    .clickable { scanMode = "template" }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "🎮 Interactive Simulator",
                    color = if (scanMode == "template") SoftGold else TextLight,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (scanMode == "real_photo") PremiumAccent.copy(0.15f) else DarkGreyCard)
                    .border(1.dp, if (scanMode == "real_photo") PremiumAccent else Color.Transparent, RoundedCornerShape(12.dp))
                    .clickable { scanMode = "real_photo" }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "📸 Upload Real Screenshot",
                    color = if (scanMode == "real_photo") PremiumAccent else TextLight,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (scanMode == "template") {
            // Horizontal selections for simulator
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(mockTemplates) { template ->
                    val isSelected = selectedTemplate.id == template.id
                    Box(
                        modifier = Modifier
                            .width(135.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) template.color.copy(0.15f) else DarkGreyCard)
                            .border(
                                1.dp,
                                if (isSelected) template.color else TextGray.copy(alpha = 0.2f),
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { onTemplateSelected(template) }
                            .padding(10.dp)
                    ) {
                        Column {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(template.color)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(template.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            Text(template.cost, color = NeonGold, fontSize = 11.sp, fontWeight = FontWeight.Black)
                            Text(template.description, color = TextGray, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        } else {
            // Custom photo picker section
            Card(
                colors = CardDefaults.cardColors(containerColor = SlateGrey),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp)
                    .border(1.dp, PremiumAccent.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { photoPickerLauncher.launch("image/*") }
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.CloudUpload,
                        contentDescription = "Upload gallery screenshot",
                        tint = PremiumAccent,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (customBitmap != null) "Change Selected Screenshot/Photo" else "Select Receipt Photo or Screenshot",
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontSize = 13.sp
                    )
                    Text(
                        text = "Browse Device Storage / Image Gallery",
                        color = TextGray,
                        fontSize = 10.sp
                    )
                }
            }
        }

        // Live Scanning Grid Render
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(SlateGrey)
                .border(2.dp, if (scanMode == "template") selectedTemplate.color.copy(alpha = 0.25f) else PremiumAccent.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
                .padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            if (scanMode == "real_photo" && customBitmap != null) {
                // Draw custom selected photo with scanning effect!
                Image(
                    bitmap = customBitmap.asImageBitmap(),
                    contentDescription = "Selected Receipt Screenshot / Photo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(12.dp))
                        .drawWithContent {
                            drawContent()
                            if (isScanning) {
                                val lineY = size.height * scannerProgress
                                drawLine(
                                    color = PremiumAccent,
                                    start = Offset(0f, lineY),
                                    end = Offset(size.width, lineY),
                                    strokeWidth = 3.dp.toPx()
                                )
                            }
                        }
                )
            } else if (scanMode == "real_photo") {
                // If custom mode is active but bitmap is empty
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxSize().background(ObsidianDark, RoundedCornerShape(12.dp))
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PhotoSizeSelectActual,
                        contentDescription = "No photo selected",
                        tint = TextGray.copy(alpha = 0.5f),
                        modifier = Modifier.size(50.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Device Image Placeholder",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Tap the picker above to import any receipt, invoice, or physical warranty card.",
                        color = TextGray,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            } else {
                // Visual Receipt rendering using Jetpack Compose Layouts
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.White, RoundedCornerShape(12.dp))
                        .padding(14.dp)
                        .drawWithContent {
                            drawContent()
                            if (isScanning) {
                                val lineY = size.height * scannerProgress
                                drawLine(
                                    color = selectedTemplate.color,
                                    start = Offset(0f, lineY),
                                    end = Offset(size.width, lineY),
                                    strokeWidth = 3.dp.toPx()
                                )
                            }
                        }
                ) {
                    // Receipt styled texts
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(selectedTemplate.title.uppercase(), color = Color.Black, fontSize = 16.sp, fontWeight = FontWeight.Black)
                                Text("TRANSACTION ID: ST-" + selectedTemplate.id.hashCode().toString().take(6).uppercase(Locale.US), color = Color.Gray, fontSize = 9.sp)
                            }
                            Text(selectedTemplate.cost, color = Color.Black, fontSize = 16.sp, fontWeight = FontWeight.Black)
                        }
                        Divider(color = Color.Gray.copy(alpha = 0.4f), thickness = 1.dp, modifier = Modifier.padding(vertical = 8.dp))
                        Text("LEDGER PROOF DESCRIPTION", color = Color.Gray, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                        Text(selectedTemplate.description, color = Color.DarkGray, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "BODY CONTENT SENT TO GEMINI: " + selectedTemplate.bodyText,
                            color = Color.LightGray,
                            fontSize = 8.sp,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 10.sp
                        )
                    }
                }
            }

            if (isScanning) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(0.75f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = NeonGold)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Gemini OCR extraction active...", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Floating action run scan
        Button(
            onClick = {
                if (scanMode == "real_photo") {
                    if (customBitmap != null) {
                        onScanTriggered(customBitmap)
                    } else {
                        Toast.makeText(context, "Please upload or select a receipt photo or screenshot first!", Toast.LENGTH_LONG).show()
                    }
                } else {
                    val compiledBitmap = drawSimulatorReceiptBitmap(context, selectedTemplate)
                    onScanTriggered(compiledBitmap)
                }
            },
            enabled = !isScanning,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (scanMode == "template") selectedTemplate.color else PremiumAccent,
                disabledContainerColor = TextGray
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.DocumentScanner,
                contentDescription = "Trigger OCR Scanner scan line",
                tint = ObsidianDark
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (scanMode == "real_photo") "Scan Selected Screenshot with Gemini" else "Trigger Gemini OCR Engine Scan",
                color = ObsidianDark,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
        }
    }
}

@Composable
fun SimulatedAdManagerScreen(
    onAdComplete: () -> Unit,
    onAdCanceled: () -> Unit
) {
    var timerSeconds by remember { mutableStateOf(5) }

    LaunchedEffect(Unit) {
        while (timerSeconds > 0) {
            delay(1000)
            timerSeconds--
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxSize()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.End
            ) {
                IconButton(onClick = onAdCanceled) {
                    Icon(Icons.Filled.Close, contentDescription = "Close Simulated Ad", tint = Color.LightGray)
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.weight(8f)
            ) {
                Box(
                    modifier = Modifier
                        .size(120.dp)
                        .clip(CircleShape)
                        .background(NeonGold.copy(0.1f)),
                    contentAlignment = Alignment.Center
                ) {
                    // Numerical dynamic state ticker
                    Text(
                        timerSeconds.toString(),
                        fontSize = 55.sp,
                        fontWeight = FontWeight.Bold,
                        color = NeonGold
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = "Google AdMob Client Simulator",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "Rewarding your profile daily ad token. Please do not close or exit the countdown loop to claim scanning benefits.",
                    textAlign = TextAlign.Center,
                    color = TextGray,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )

                Spacer(modifier = Modifier.height(35.dp))

                // Action Claims
                Button(
                    onClick = onAdComplete,
                    enabled = timerSeconds == 0,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PremiumAccent,
                        disabledContainerColor = DarkGreyCard
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = if (timerSeconds > 0) "Completing transmission video..." else "Claim 24-Hour Scan Ticket ✅",
                        color = if (timerSeconds > 0) TextGray else ObsidianDark,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/**
 * Draws the visual simulator transaction context onto an actual Canvas Bitmap buffer
 * so we can pass high-fidelity Multimodal data streams right to the Gemini OCR models!
 */
fun drawSimulatorReceiptBitmap(context: Context, template: MockReceiptTemplate): Bitmap {
    val bitmap = Bitmap.createBitmap(550, 400, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val backgroundPaint = Paint().apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.FILL
    }
    canvas.drawRect(0f, 0f, 550f, 400f, backgroundPaint)

    val textPaint = Paint().apply {
        color = android.graphics.Color.BLACK
        textSize = 21f
        isAntiAlias = true
    }

    val headerPaint = Paint().apply {
        color = android.graphics.Color.DKGRAY
        textSize = 28f
        isFakeBoldText = true
        isAntiAlias = true
    }

    canvas.drawText("SNAPVAULT TRANSACTION DEPOSIT", 40f, 55f, headerPaint)
    canvas.drawText("Merchant Store Ref: " + template.title, 40f, 100f, textPaint)
    canvas.drawText("Rate pricing index: " + template.cost, 40f, 140f, textPaint)
    canvas.drawText("Category type index: " + template.description, 40f, 180f, textPaint)
    
    // Draw raw textual context for receipt parsing
    val bodyWords = template.bodyText.split(" ")
    var x = 40f
    var y = 230f
    val linePaint = Paint().apply {
        color = android.graphics.Color.GRAY
        textSize = 14f
        isAntiAlias = true
    }
    
    var currentLine = StringBuilder()
    for (word in bodyWords) {
        currentLine.append(word).append(" ")
        if (currentLine.length > 55) {
            canvas.drawText(currentLine.toString(), x, y, linePaint)
            y += 24f
            currentLine = StringBuilder()
        }
    }
    if (currentLine.isNotEmpty()) {
        canvas.drawText(currentLine.toString(), x, y, linePaint)
    }

    return bitmap
}

/**
 * Loads a Bitmap from an Android URI safely supporting all SDK levels.
 */
fun loadBitmapFromUri(context: Context, uri: Uri): Bitmap? {
    return try {
        val original = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
            android.graphics.ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.isMutableRequired = true
            }
        } else {
            @Suppress("DEPRECATION")
            android.provider.MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
        }
        val maxDim = 1200f
        val scale = Math.min(maxDim / original.width, maxDim / original.height)
        if (scale < 1f) {
            val resized = Bitmap.createScaledBitmap(original, (original.width * scale).toInt(), (original.height * scale).toInt(), true)
            if (resized != original) original.recycle()
            resized
        } else {
            original
        }
    } catch (_: Throwable) {
        null
    }
}

@Composable
fun AIRemindersScreen(viewModel: ReceiptViewModel) {
    val aiReminders by viewModel.aiReminders.collectAsStateWithLifecycle()
    val isAnalyzingReminder by viewModel.isAnalyzingReminder.collectAsStateWithLifecycle()
    val context = LocalContext.current
    
    var commandInput by remember { mutableStateOf("") }
    
    // Setup Native Speech recognition launcher
    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
        onResult = { result ->
            if (result.resultCode == android.app.Activity.RESULT_OK) {
                val data = result.data
                val results = data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)
                val spokenText = results?.firstOrNull() ?: ""
                if (spokenText.isNotEmpty()) {
                    commandInput = spokenText
                    Toast.makeText(context, "Transcribed: \"$spokenText\"", Toast.LENGTH_SHORT).show()
                }
            }
        }
    )

    fun launchVoiceInput() {
        try {
            val intent = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Speak streaming or broadcast reminder...")
            }
            speechLauncher.launch(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "Native mic engine not accessible. Typing fallback active.", Toast.LENGTH_SHORT).show()
        }
    }

    val presetCommands = listOf(
        "FIFA Stream" to "Remind me to watch the FIFA World Cup 2026 matches on Cristiano Ronaldo's backed CazéTV YouTube channel.",
        "F1 Grand Prix" to "Schedule F1 Monaco Grand Prix live stream on Twitch tomorrow at 18:00.",
        "SpaceX Mars" to "Notify me to watch SpaceX Starship launch live YouTube stream in 5 hours.",
        "Netflix Premium" to "Alert my Netflix subscription payment renewal cycle of $15.49 next month."
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(12.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = SlateGrey),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, NeonGold.copy(alpha = 0.2f), RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = "Core AI Auto Scheduling",
                            tint = NeonGold,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "VocaMind AI Smart Reminders",
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Real-time AI voice-driven scheduler. Processes natural language/audio regarding sports, live-streams, or broadcasts, converting standard event times into your local OS timezone and auto-pairing direct streaming hyper-links.",
                        color = TextLight,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "ACTIVE REGION TIMEZONE",
                                color = NeonGold,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp
                            )
                            Text(
                                text = java.util.TimeZone.getDefault().id,
                                color = TextLight,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "CURRENT SYNCED TIME",
                                color = NeonGold,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp
                            )
                            val formattedTime = SimpleDateFormat("HH:mm:ss (z)", Locale.getDefault()).format(Date())
                            Text(
                                text = formattedTime,
                                color = TextLight,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "VOICE INPUT TRANSCRIPT COMMAND",
                color = TextGray,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp,
                modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = commandInput,
                    onValueChange = { commandInput = it },
                    placeholder = { Text("Describe event renewal or match streams...", fontSize = 13.sp) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_command_input"),
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, color = TextLight),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NeonGold,
                        unfocusedBorderColor = TextGray.copy(alpha = 0.3f),
                        focusedContainerColor = SlateGrey,
                        unfocusedContainerColor = SlateGrey,
                        focusedTextColor = TextLight,
                        unfocusedTextColor = TextLight,
                        focusedPlaceholderColor = TextGray,
                        unfocusedPlaceholderColor = TextGray
                    ),
                    shape = RoundedCornerShape(12.dp)
                )

                IconButton(
                    onClick = { launchVoiceInput() },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(NeonGold)
                        .testTag("voice_dictation_mic_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Mic,
                        contentDescription = "Capture Voice input SpeechToText",
                        tint = ObsidianDark,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }

        item {
            Column {
                Text(
                    text = "Tap Quick Simulated Presets:",
                    color = TextGray,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(presetCommands) { (name, command) ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(SlateGrey)
                                .border(1.dp, TextGray.copy(alpha = 0.2f), RoundedCornerShape(14.dp))
                                .clickable {
                                    commandInput = command
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "✨ " + name,
                                fontSize = 11.sp,
                                color = TextLight,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        item {
            Button(
                onClick = {
                    if (commandInput.isBlank()) {
                        Toast.makeText(context, "Please input a transcript command or tap a preset above!", Toast.LENGTH_SHORT).show()
                    } else {
                        viewModel.parseAndSaveSmartReminder(commandInput) { success ->
                            if (success) {
                                Toast.makeText(context, "AI Reminders paired successfully & alarm registered!", Toast.LENGTH_LONG).show()
                                commandInput = ""
                            }
                        }
                    }
                },
                enabled = !isAnalyzingReminder,
                colors = ButtonDefaults.buttonColors(
                    containerColor = NeonGold,
                    disabledContainerColor = DarkGreyCard
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("analyze_reminder_button")
            ) {
                if (isAnalyzingReminder) {
                    CircularProgressIndicator(color = ObsidianDark, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Converting times & link mappings...", color = ObsidianDark, fontWeight = FontWeight.Bold)
                } else {
                    Icon(imageVector = Icons.Filled.Star, contentDescription = "Parse input", tint = ObsidianDark)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Analyze & Schedule Alerts", color = ObsidianDark, fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            Text(
                text = "ACTIVE SCHEDULED REMINDERS (${aiReminders.size})",
                color = NeonGold,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        if (aiReminders.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DarkGreyCard),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Filled.NotificationsOff,
                            contentDescription = "Empty active alerts",
                            tint = TextGray.copy(alpha = 0.5f),
                            modifier = Modifier.size(45.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "No active scheduled AI Reminders",
                            color = TextLight,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Enter a match, broadcast or event description above to schedule custom push alerts instantly.",
                            color = TextGray,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(aiReminders) { reminder ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, TextGray.copy(alpha = 0.15f), RoundedCornerShape(14.dp)),
                    colors = CardDefaults.cardColors(containerColor = DarkGreyCard),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(NeonGold.copy(0.12f))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "AI Remind Schedule",
                                    color = NeonGold,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (BuildConfig.DEBUG) IconButton(
                                    onClick = {
                                        viewModel.scheduleAIReminderAlarm(reminder, immediately = true)
                                        Toast.makeText(context, "Debug test alarm in 5 seconds.", Toast.LENGTH_LONG).show()
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.NotificationsActive,
                                        contentDescription = "Trigger immediate test",
                                        tint = PremiumAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.deleteAIReminder(reminder) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = "Delete alarm item",
                                        tint = Color(0xFFFF5252),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = reminder.title,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = reminder.description,
                            fontSize = 12.sp,
                            color = TextLight,
                            lineHeight = 16.sp
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        Divider(color = TextGray.copy(alpha = 0.1f))
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.Schedule,
                                        contentDescription = "Target alarm timer",
                                        tint = TextGray,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Target Time (Local OS)",
                                        fontSize = 10.sp,
                                        color = TextGray
                                    )
                                }
                                Text(
                                    text = reminder.targetLocalTime,
                                    fontSize = 12.sp,
                                    color = SoftGold,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
                            Button(
                                onClick = { 
                                    try {
                                        uriHandler.openUri(reminder.deepLinkUrl)
                                    } catch (e: Exception) {
                                        Toast.makeText(context, "No app launcher matched link: ${reminder.deepLinkUrl}", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = PremiumAccent),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = "Open stream",
                                    tint = ObsidianDark,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = reminder.buttonLabel,
                                    fontSize = 10.sp,
                                    color = ObsidianDark,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }
                    }
                }
            }
        }
        item {
            Spacer(modifier = Modifier.height(110.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceAssistantBottomSheet(
    onDismissRequest: () -> Unit,
    viewModel: ReceiptViewModel
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val isPremium by viewModel.isPremium.collectAsStateWithLifecycle()
    
    // Voice/Transcription/Processing state
    // States: "TAP_TO_SPEAK", "LISTENING", "PROCESSING_GEMINI", "REVIEW_AND_CONFIRM", "SUCCESS", "ERROR"
    var state by remember { mutableStateOf("TAP_TO_SPEAK") }
    var transcriptionResult by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf("") }
    var customInputText by remember { mutableStateOf("") }

    // Parsed smart reminder form fields
    var parsedId by remember { mutableStateOf("") }
    var parsedTitle by remember { mutableStateOf("") }
    var parsedTime by remember { mutableStateOf("") }
    var parsedUrl by remember { mutableStateOf("") }
    var parsedBody by remember { mutableStateOf("") }
    var parsedDesc by remember { mutableStateOf("") }
    var parsedActionType by remember { mutableStateOf("") }
    var parsedButtonLabel by remember { mutableStateOf("") }

    // Helper to request voice parsing via Gemini and fill out the interactive forms
    fun parseIntent(spokenText: String) {
        if (spokenText.isBlank()) return
        transcriptionResult = spokenText
        state = "PROCESSING_GEMINI"
        viewModel.parseSmartReminderIntent(spokenText) { reminder ->
            if (reminder != null) {
                parsedId = reminder.id
                parsedTitle = reminder.title
                parsedTime = reminder.targetLocalTime
                parsedUrl = reminder.deepLinkUrl
                parsedBody = reminder.body
                parsedDesc = reminder.description
                parsedActionType = reminder.actionType
                parsedButtonLabel = reminder.buttonLabel
                state = "REVIEW_AND_CONFIRM"
            } else {
                state = "ERROR"
                errorMessage = "AI timezone parsing failed. Please check Gemini model access."
            }
        }
    }

    // Setup speech recognizer
    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
        onResult = { result ->
            if (result.resultCode == android.app.Activity.RESULT_OK) {
                val data = result.data
                val results = data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)
                val spokenText = results?.firstOrNull() ?: ""
                if (spokenText.isNotEmpty()) {
                    parseIntent(spokenText)
                } else {
                    state = "TAP_TO_SPEAK"
                }
            } else {
                state = "TAP_TO_SPEAK"
            }
        }
    )

    fun startListening() {
        if (!viewModel.hasScannerAccess()) {
            state = "ERROR"
            errorMessage = "Complementary Ad Token or Premium Lifetime Access required to use AI Voice scheduling math."
            Toast.makeText(context, "Premium/Ad Token required for AI features!", Toast.LENGTH_LONG).show()
            return
        }
        try {
            state = "LISTENING"
            val intent = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Describe stream live broadcast event match...")
            }
            speechLauncher.launch(intent)
        } catch (e: Exception) {
            state = "ERROR"
            errorMessage = "Native voice engine not available. Please type or choose a quick demo preset."
        }
    }

    // Direct Overlay UI for maximum safety, response, and crash prevention in headless/automated/emulator environments
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f))
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null
            ) {
                onDismissRequest()
            },
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(ObsidianDark)
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null
                ) { /* block dismiss propagation */ }
                .navigationBarsPadding()
                .padding(24.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Drag handle at top of overlay sheet
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(TextGray.copy(alpha = 0.4f))
                    .align(Alignment.CenterHorizontally)
            )

            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Mic,
                    contentDescription = "Active Mic Indicator",
                    tint = NeonGold
                )
                Text(
                    text = "VocaMind AI Assistant",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
            
            // Subtitle
            Text(
                text = "Hold or tap the mic to speak an automatic timezone-converted reminder intent.",
                fontSize = 12.sp,
                color = TextGray,
                textAlign = TextAlign.Center
            )

            val hasAccess = viewModel.hasScannerAccess()
            if (!hasAccess) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SlateGrey),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                        text = "🎟️ Access Locked",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = NeonGold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "To test speech recognition, please unlock lifetime premium or watch a sponsored integration ad first in the Reminders tab.",
                            fontSize = 11.sp,
                            color = TextLight,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Elegant voice visualizer or breath circle
            if (state == "TAP_TO_SPEAK" || state == "LISTENING" || state == "PROCESSING_GEMINI") {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(130.dp)
                ) {
                    val infiniteTransition = rememberInfiniteTransition(label = "voice_wave")
                    val pulseScale by infiniteTransition.animateFloat(
                        initialValue = 0.9f,
                        targetValue = 1.3f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(1100, easing = LinearEasing),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "pulse_scale"
                    )
                    val pulseAlpha by infiniteTransition.animateFloat(
                        initialValue = 0.2f,
                        targetValue = 0.5f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(1100, easing = LinearEasing),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "pulse_alpha"
                    )

                    if (state == "LISTENING" || state == "PROCESSING_GEMINI") {
                        Box(
                            modifier = Modifier
                                .size(100.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            NeonGold.copy(alpha = pulseAlpha),
                                            Color.Transparent
                                        )
                                    )
                                )
                                .drawWithContent {
                                    drawCircle(
                                        color = NeonGold.copy(alpha = pulseAlpha),
                                        radius = size.minDimension / 2 * pulseScale
                                    )
                                }
                        )
                    }

                    IconButton(
                        onClick = {
                            if (state != "PROCESSING_GEMINI") {
                                startListening()
                            }
                        },
                        modifier = Modifier
                            .size(80.dp)
                            .clip(CircleShape)
                            .background(
                                if (state == "LISTENING") NeonGold else SlateGrey
                            )
                    ) {
                        if (state == "PROCESSING_GEMINI") {
                            CircularProgressIndicator(color = NeonGold, modifier = Modifier.size(36.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Mic,
                                contentDescription = "Tap to launch speak recognizer overlay",
                                tint = if (state == "LISTENING") ObsidianDark else NeonGold,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }
                }
            }

            // REVIEW AND CONFIRM EDITABLE FORM SECTION
            if (state == "REVIEW_AND_CONFIRM") {
                Text(
                    text = "✍️ Review & Confirm Extracted Details",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = NeonGold,
                    modifier = Modifier.align(Alignment.Start)
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SlateGrey)
                        .border(1.dp, TextGray.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Form field: Title
                    Column {
                        Text(
                            text = "REMINDER TITLE",
                            color = NeonGold,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        OutlinedTextField(
                            value = parsedTitle,
                            onValueChange = { parsedTitle = it },
                            modifier = Modifier.fillMaxWidth().testTag("confirm_title_input"),
                            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, color = TextLight),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = NeonGold,
                                unfocusedBorderColor = TextGray.copy(alpha = 0.2f),
                                focusedTextColor = TextLight,
                                unfocusedTextColor = TextLight
                            )
                        )
                    }

                    // Form field: Target DateTime (converted timezone)
                    Column {
                        Text(
                            text = "LOCAL TARGET DATE-TIME (YYYY-MM-DD HH:MM:SS)",
                            color = NeonGold,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        OutlinedTextField(
                            value = parsedTime,
                            onValueChange = { parsedTime = it },
                            modifier = Modifier.fillMaxWidth().testTag("confirm_time_input"),
                            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, color = TextLight),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = NeonGold,
                                unfocusedBorderColor = TextGray.copy(alpha = 0.2f),
                                focusedTextColor = TextLight,
                                unfocusedTextColor = TextLight
                            )
                        )
                    }

                    // Form field: Destination URL Link
                    Column {
                        Text(
                            text = "DESTINATION URL LINK",
                            color = NeonGold,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        OutlinedTextField(
                            value = parsedUrl,
                            onValueChange = { parsedUrl = it },
                            modifier = Modifier.fillMaxWidth().testTag("confirm_url_input"),
                            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, color = TextLight),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = NeonGold,
                                unfocusedBorderColor = TextGray.copy(alpha = 0.2f),
                                focusedTextColor = TextLight,
                                unfocusedTextColor = TextLight
                            )
                        )
                    }

                    // Form field: Notification text / info tray message
                    Column {
                        Text(
                            text = "NOTIFICATION MESSAGE DETAILS",
                            color = NeonGold,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        OutlinedTextField(
                            value = parsedBody,
                            onValueChange = { parsedBody = it },
                            modifier = Modifier.fillMaxWidth().testTag("confirm_body_input"),
                            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, color = TextLight),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = NeonGold,
                                unfocusedBorderColor = TextGray.copy(alpha = 0.2f),
                                focusedTextColor = TextLight,
                                unfocusedTextColor = TextLight
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = {
                        val editedReminder = AIReminder(
                            id = parsedId.ifEmpty { java.util.UUID.randomUUID().toString().take(8) },
                            title = parsedTitle,
                            description = parsedDesc.ifEmpty { "Dynamic verified stream schedule" },
                            targetLocalTime = parsedTime,
                            actionType = parsedActionType.ifEmpty { "DeepLink" },
                            deepLinkUrl = parsedUrl,
                            body = parsedBody,
                            buttonLabel = parsedButtonLabel.ifEmpty { "Watch Live" }
                        )
                        viewModel.commitAndScheduleAIReminder(editedReminder)
                        state = "SUCCESS"
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonGold),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("confirm_schedule_submit_button")
                ) {
                    Icon(imageVector = Icons.Filled.Check, contentDescription = "Confirm", tint = ObsidianDark)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Confirm & Schedule Event", color = ObsidianDark, fontWeight = FontWeight.Bold)
                }
            }

            // Status message
            if (state != "REVIEW_AND_CONFIRM") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val statusText = when (state) {
                        "TAP_TO_SPEAK" -> "Tap microphone to dictate match details"
                        "LISTENING" -> "Listening... Describe live broadcast event"
                        "PROCESSING_GEMINI" -> "Gemini converting local timezones..."
                        "SUCCESS" -> "Successfully scheduled reminder!"
                        "ERROR" -> "Action requires premium activation"
                        else -> "Ready"
                    }
                    
                    Text(
                        text = statusText,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (state == "ERROR") Color(0xFFFF5252) else NeonGold,
                        textAlign = TextAlign.Center
                    )

                    if (transcriptionResult.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(DarkGreyCard)
                                .border(1.dp, TextGray.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                                .padding(14.dp)
                        ) {
                            Column {
                                Text(
                                    text = "TRANSCRIPT RESULT",
                                    fontSize = 10.sp,
                                    color = TextGray,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.5.sp
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = transcriptionResult,
                                    fontSize = 13.sp,
                                    color = TextLight,
                                    lineHeight = 18.sp
                                )
                            }
                        }
                    }

                    if (state == "ERROR" && errorMessage.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = errorMessage,
                            fontSize = 11.sp,
                            color = TextGray,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // Manual Text Input Fallback if speech recognizer is not available on Android Emulator
            if (state == "TAP_TO_SPEAK" || state == "ERROR") {
                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(color = TextGray.copy(alpha = 0.1f))
                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Type live-stream/broadcast text query:",
                    fontSize = 11.sp,
                    color = TextGray,
                    modifier = Modifier.align(Alignment.Start)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = customInputText,
                        onValueChange = { customInputText = it },
                        placeholder = { Text("e.g., FIFA Qatar rematch on Youtube tomorrow at 2 PM", fontSize = 12.sp, color = TextGray) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("voice_assistant_manual_text_input"),
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, color = TextLight),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NeonGold,
                            unfocusedBorderColor = TextGray.copy(alpha = 0.3f),
                            focusedContainerColor = SlateGrey,
                            unfocusedContainerColor = SlateGrey,
                            focusedTextColor = TextLight,
                            unfocusedTextColor = TextLight,
                            focusedPlaceholderColor = TextGray,
                            unfocusedPlaceholderColor = TextGray
                        ),
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true,
                        trailingIcon = {
                            if (customInputText.isNotBlank()) {
                                IconButton(
                                    onClick = { customInputText = "" }
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Clear content",
                                        tint = TextGray,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    )
                    
                    IconButton(
                        onClick = {
                            if (customInputText.isNotBlank()) {
                                if (!viewModel.hasScannerAccess()) {
                                    state = "ERROR"
                                    errorMessage = "Please unlock Premium or watch a rewarded ad first in the Reminders tab!"
                                    return@IconButton
                                }
                                val textToSend = customInputText
                                customInputText = ""
                                parseIntent(textToSend)
                            }
                        },
                        enabled = customInputText.isNotBlank(),
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = if (customInputText.isNotBlank()) NeonGold else SlateGrey,
                            contentColor = if (customInputText.isNotBlank()) ObsidianDark else TextGray
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Send,
                            contentDescription = "Process query command",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Quick Presets (allow mock testing or quick interaction)
            if (state == "TAP_TO_SPEAK" || state == "ERROR") {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Speed demo presets (bypasses device mic):",
                    fontSize = 11.sp,
                    color = TextGray,
                    modifier = Modifier.align(Alignment.Start)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val presets = listOf(
                        "FIFA Qatar rematch" to "Remind me to watch the FIFA game on Cristiano Ronaldo's backed CazéTV YouTube channel.",
                        "Formula 1 Live" to "Schedule Formula 1 Grand Prix live stream tomorrow on Twitch at 18:00.",
                        "Netflix Cycle" to "Alert my Netflix subscription payment renewal cycle next month."
                    )
                    for ((name, command) in presets) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(SlateGrey)
                                .clickable {
                                    if (!viewModel.hasScannerAccess()) {
                                        state = "ERROR"
                                        errorMessage = "Please unlock Premium or watch a rewarded ad first in the Reminders tab!"
                                        return@clickable
                                    }
                                    parseIntent(command)
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "✨ $name",
                                fontSize = 11.sp,
                                color = TextLight,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismissRequest,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextLight),
                    border = BorderStroke(1.dp, TextGray.copy(alpha = 0.3f))
                ) {
                    Text("Close")
                }

                if (state == "SUCCESS" || state == "ERROR" || state == "REVIEW_AND_CONFIRM") {
                    Button(
                        onClick = {
                            state = "TAP_TO_SPEAK"
                            transcriptionResult = ""
                            errorMessage = ""
                            parsedId = ""
                            parsedTitle = ""
                            parsedTime = ""
                            parsedUrl = ""
                            parsedBody = ""
                            parsedDesc = ""
                            parsedActionType = ""
                            parsedButtonLabel = ""
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = NeonGold)
                    ) {
                        Text("Reset Assistant", color = ObsidianDark, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

