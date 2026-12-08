package com.myshare.premium.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import com.myshare.premium.R
import com.myshare.premium.net.NearbyHolder
import com.myshare.premium.data.HistoryStore
import com.myshare.premium.ui.theme.CardColor
import com.myshare.premium.ui.theme.CyanColor
import com.myshare.premium.ui.theme.MutedColor
import com.myshare.premium.ui.theme.VioletColor

private const val SCREEN_HOME = 0
private const val SCREEN_RECEIVE = 1

private data class TabItem(val label: Int, val icon: ImageVector)

private val tabs = listOf(
    TabItem(R.string.tab_home, Icons.Filled.Home),
    TabItem(R.string.tab_files, Icons.AutoMirrored.Filled.List),
    TabItem(R.string.tab_history, Icons.Filled.DateRange),
    TabItem(R.string.tab_settings, Icons.Filled.Settings)
)

private fun createPairingQrBitmap(value: String): Bitmap? = try {
    val matrix = QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, 420, 420)
    Bitmap.createBitmap(420, 420, Bitmap.Config.ARGB_8888).also { bitmap ->
        for (x in 0 until 420) {
            for (y in 0 until 420) {
                bitmap.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
            }
        }
    }
} catch (_: Exception) {
    null
}

@Composable
fun MyShareApp() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var screen by rememberSaveable { mutableIntStateOf(SCREEN_HOME) }

    BackHandler(enabled = screen == SCREEN_RECEIVE) { screen = SCREEN_HOME }
    BackHandler(enabled = screen == SCREEN_HOME && tab != 0) { tab = 0 }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = CardColor) {
                tabs.forEachIndexed { index, item ->
                    NavigationBarItem(
                        selected = tab == index,
                        onClick = {
                            tab = index
                            screen = SCREEN_HOME
                        },
                        icon = { Icon(item.icon, contentDescription = null) },
                        label = { Text(stringResource(item.label)) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = CyanColor,
                            selectedTextColor = CyanColor,
                            unselectedIconColor = MutedColor,
                            unselectedTextColor = MutedColor,
                            indicatorColor = VioletColor
                        )
                    )
                }
            }
        }
    ) { padding ->
        androidx.compose.foundation.layout.Box(
            modifier = Modifier.padding(padding).fillMaxSize()
        ) {
            when {
                screen == SCREEN_RECEIVE -> ReceiveScreen(onBack = { screen = SCREEN_HOME })
                tab == 0 -> HomeScreen(
                    onSend = { tab = 1 },
                    onReceive = { screen = SCREEN_RECEIVE }
                )
                tab == 1 -> SendScreen(onBack = { tab = 0 })
                tab == 2 -> HistoryScreen()
                else -> SettingsScreen()
            }
        }
    }
}

@Composable
fun HomeScreen(onSend: () -> Unit, onReceive: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    "MYSHARE",
                    color = CyanColor,
                    fontSize = 13.sp,
                    letterSpacing = 2.sp
                )
                Text(
                    "Share at full quality.",
                    color = Color.White,
                    fontSize = 26.sp
                )
            }
            Card(
                shape = RoundedCornerShape(50.dp),
                colors = CardDefaults.cardColors(containerColor = CardColor)
            ) {
                Text(
                    "PRIVATE  •  LOCAL",
                    color = CyanColor,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = CardColor)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("YOUR FILES. YOUR DEVICES.", color = CyanColor, fontSize = 11.sp, letterSpacing = 1.4.sp)
                Text(
                    "Move memories\nat full quality.",
                    color = Color.White,
                    fontSize = 29.sp,
                    lineHeight = 34.sp
                )
                Text(
                    "Send photos, videos and documents directly to a nearby Android phone. No cloud upload required.",
                    color = MutedColor,
                    fontSize = 14.sp,
                    lineHeight = 21.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onSend,
                        modifier = Modifier.weight(1f).height(54.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CyanColor)
                    ) {
                        Icon(Icons.Filled.Send, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Send files")
                    }
                    Button(
                        onClick = onReceive,
                        modifier = Modifier.weight(1f).height(54.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = VioletColor)
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Receive")
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Card(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = CardColor)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("01", color = VioletColor, fontSize = 12.sp)
                    Text("Direct transfer", color = Color.White, fontSize = 14.sp)
                    Text("Phone to phone", color = MutedColor, fontSize = 11.sp)
                }
            }
            Card(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = CardColor)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("02", color = CyanColor, fontSize = 12.sp)
                    Text("Secure session", color = Color.White, fontSize = 14.sp)
                    Text("Encrypted channel", color = MutedColor, fontSize = 11.sp)
                }
            }
            Card(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = CardColor)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("03", color = VioletColor, fontSize = 12.sp)
                    Text("Full quality", color = Color.White, fontSize = 14.sp)
                    Text("Original files", color = MutedColor, fontSize = 11.sp)
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("GET STARTED", color = CyanColor, fontSize = 12.sp, letterSpacing = 1.5.sp)
            Text("Ready in a few steps", color = Color.White, fontSize = 20.sp)
            listOf(
                "Connect both phones to the same Wi-Fi network or hotspot.",
                "Open Receive on the phone that will get the files.",
                "Choose files on this phone and find the nearby device.",
                "Approve the incoming request on the receiving phone."
            ).forEachIndexed { index, instruction ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(15.dp),
                    colors = CardDefaults.cardColors(containerColor = CardColor)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            (index + 1).toString().padStart(2, '0'),
                            color = CyanColor,
                            fontSize = 14.sp
                        )
                        Text(instruction, color = MutedColor, fontSize = 13.sp, lineHeight = 19.sp)
                    }
                }
            }
        }
        Text(
            "MyShare keeps transfers on your local connection. Keep the receiving screen active while waiting for a transfer.",
            color = MutedColor,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            modifier = Modifier.padding(bottom = 12.dp)
        )
    }
}

@Composable
private fun SettingsScreen() {
    val context = LocalContext.current
    val manager = remember { NearbyHolder.get(context) }
    var historyCount by remember { mutableIntStateOf(HistoryStore.load(context).size) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var showDeviceNameDialog by remember { mutableStateOf(false) }
    var editedDeviceName by remember { mutableStateOf(manager.deviceName) }
    var pairingDraft by remember { mutableStateOf(manager.pairingCode) }
    var pairingMessage by remember { mutableStateOf("") }
    val pairingQr = remember(manager.pairingCode) {
        if (manager.pairingCode.length == 64) {
            createPairingQrBitmap("MYSHARE_PAIR_V1:" + manager.pairingCode)
        } else null
    }

    if (showDeviceNameDialog) {
        AlertDialog(
            onDismissRequest = { showDeviceNameDialog = false },
            title = { Text("Change device name") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editedDeviceName,
                        onValueChange = { editedDeviceName = it.take(32) },
                        label = { Text("Device name") },
                        singleLine = true
                    )
                    Text("Use 1–32 characters. This name is shown to nearby MyShare devices.", color = MutedColor, fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (manager.updateDeviceName(editedDeviceName)) showDeviceNameDialog = false
                }) { Text("Save", color = CyanColor) }
            },
            dismissButton = {
                TextButton(onClick = { showDeviceNameDialog = false }) { Text("Cancel", color = MutedColor) }
            }
        )
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            title = { Text("Clear transfer history?") },
            text = { Text("This removes the saved transfer records from this device. Received files will not be deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    HistoryStore.clear(context)
                    historyCount = 0
                    showClearHistoryDialog = false
                }) {
                    Text("Clear history", color = CyanColor)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text("Cancel", color = MutedColor)
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "PERSONALISE YOUR SHARE EXPERIENCE",
                color = MutedColor,
                fontSize = 10.sp,
                letterSpacing = 1.5.sp
            )
            Text("Settings", color = Color.White, fontSize = 29.sp)
            Text(
                "Manage your device, connection and security preferences.",
                color = MutedColor,
                fontSize = 13.sp
            )
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = CardColor)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("DEVICE", color = MutedColor, fontSize = 12.sp)
                Text(manager.deviceName, color = Color.White, fontSize = 19.sp)
                Text(
                    "This is the name other MyShare devices see on your local network.",
                    color = MutedColor,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 5.dp)
                )
                TextButton(onClick = {
                    editedDeviceName = manager.deviceName
                    showDeviceNameDialog = true
                }) {
                    Text("Edit device name", color = CyanColor)
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = CardColor)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("CONNECTION", color = CyanColor, fontSize = 14.sp)
                Text(
                    "Both phones must be connected to the same Wi-Fi network, or one phone can create a hotspot for the other to join.",
                    color = Color.White,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
                Text(
                    "Keep the Receive screen open while waiting for files. Nearby discovery uses Android Network Service Discovery.",
                    color = MutedColor,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 7.dp)
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = CardColor)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("TRANSFER & SECURITY", color = CyanColor, fontSize = 14.sp)
                Text(
                    "Every incoming transfer requires your approval. Files are verified with SHA-256, and interrupted transfers can keep partial data for a later resume.",
                    color = Color.White,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
                Text(
                    "Transfers use mutual pairing authentication and AES-256-GCM encryption. Both phones must use the same pairing secret. QR codes contain this secret, so only show or scan them with a trusted device.",
                    color = MutedColor,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 7.dp)
                )
                Text(
                    "Current limits: up to 500 files per transfer, 20 GB per file, and 50 GB total per transfer.",
                    color = MutedColor,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 7.dp)
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = CardColor)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("SECURE QR PAIRING", color = CyanColor, fontSize = 14.sp)
                Text(
                    "Generate a pairing secret on one phone, then scan its QR code on the other phone. The same secret must be saved on both devices.",
                    color = MutedColor,
                    fontSize = 13.sp
                )
                OutlinedTextField(
                    value = pairingDraft,
                    onValueChange = { pairingDraft = it.filterNot(Char::isWhitespace).lowercase().take(64) },
                    label = { Text("64-character pairing secret") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            try {
                                pairingDraft = manager.generatePairingCode()
                                pairingMessage = "New pairing secret generated and protected by Android Keystore. Share its QR with the other phone."
                            } catch (_: Exception) {
                                pairingMessage = "Could not protect the pairing secret on this phone. Check device security and try again."
                            }
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = VioletColor)
                    ) { Text("Generate") }
                    Button(
                        onClick = {
                            pairingMessage = if (manager.updatePairingCode(pairingDraft)) {
                                "Pairing secret saved on this phone."
                            } else {
                                "Invalid secret. Enter exactly 64 hexadecimal characters."
                            }
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = CyanColor)
                    ) { Text("Save") }
                }
                Button(
                    onClick = {
                        val options = GmsBarcodeScannerOptions.Builder()
                            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                            .build()
                        GmsBarcodeScanning.getClient(context, options).startScan()
                            .addOnSuccessListener { barcode ->
                                val raw = barcode.rawValue.orEmpty()
                                val secret = raw.removePrefix("MYSHARE_PAIR_V1:")
                                pairingDraft = secret
                                pairingMessage = if (raw.startsWith("MYSHARE_PAIR_V1:") &&
                                    manager.updatePairingCode(secret)
                                ) {
                                    "QR scanned. Matching pairing secret saved."
                                } else {
                                    "This QR code is not a valid MyShare pairing code."
                                }
                            }
                            .addOnFailureListener {
                                pairingMessage = "QR scan cancelled or unavailable. Try again."
                            }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = VioletColor)
                ) { Text("Scan pairing QR") }
                if (pairingQr != null) {
                    Image(
                        bitmap = pairingQr.asImageBitmap(),
                        contentDescription = "MyShare secure pairing QR code",
                        modifier = Modifier.align(Alignment.CenterHorizontally).width(220.dp).height(220.dp)
                    )
                    Text(
                        "Show this QR to the other phone and scan it there.",
                        color = MutedColor,
                        fontSize = 12.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                } else {
                    Text("Generate a pairing secret to create your QR code.", color = MutedColor, fontSize = 12.sp)
                }
                if (pairingMessage.isNotBlank()) {
                    Text(pairingMessage, color = CyanColor, fontSize = 12.sp)
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = CardColor)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("STORAGE", color = CyanColor, fontSize = 14.sp)
                Text(
                    "On Android 10 and newer, received files are saved in Downloads/MyShare. On older Android versions, files are saved in the app-specific Downloads/MyShare folder.",
                    color = Color.White,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
                Text(
                    "If a filename already exists, MyShare creates a numbered copy rather than replacing the existing file.",
                    color = MutedColor,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 7.dp)
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = CardColor)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("HISTORY & DATA", color = CyanColor, fontSize = 14.sp)
                Text(
                    "$historyCount saved transfer record(s). Clearing history does not delete files from Downloads.",
                    color = Color.White,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
                TextButton(
                    onClick = { showClearHistoryDialog = true },
                    enabled = historyCount > 0
                ) {
                    Text(
                        "Clear transfer history",
                        color = if (historyCount > 0) CyanColor else MutedColor
                    )
                }
            }
        }

        Text("MyShare • Android • Version 0.2", color = MutedColor, fontSize = 12.sp)
    }
}
