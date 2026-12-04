package com.myshare.premium.ui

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

@Composable
fun MyShareApp() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var screen by rememberSaveable { mutableIntStateOf(SCREEN_HOME) }

    BackHandler(enabled = screen == SCREEN_RECEIVE) { screen = SCREEN_HOME }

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
        modifier = Modifier.fillMaxSize().padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Text(
            text = stringResource(R.string.app_name),
            color = CyanColor,
            fontSize = 30.sp
        )
        Text(
            text = stringResource(R.string.home_tagline),
            color = MutedColor,
            fontSize = 14.sp
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = CardColor)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text("Share files at full quality", color = Color.White, fontSize = 20.sp)
                Text(
                    "Send photos, videos, documents and other files directly between nearby Android devices.",
                    color = MutedColor,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 8.dp, bottom = 18.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = onSend,
                        modifier = Modifier.weight(1f).height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CyanColor)
                    ) {
                        Icon(Icons.Filled.Send, contentDescription = null)
                        Spacer(Modifier.width(7.dp))
                        Text(stringResource(R.string.home_send))
                    }
                    Button(
                        onClick = onReceive,
                        modifier = Modifier.weight(1f).height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = VioletColor)
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null)
                        Spacer(Modifier.width(7.dp))
                        Text(stringResource(R.string.home_receive))
                    }
                }
            }
        }
        Text("How to connect", color = Color.White, fontSize = 18.sp)
        Text(
            "1. Connect both phones to the same Wi-Fi network or hotspot.\n2. Open Receive on one phone.\n3. Choose files on the other phone and find the receiver.\n4. The receiver must approve before files are saved.",
            color = MutedColor,
            fontSize = 14.sp,
            lineHeight = 22.sp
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
        Text("Settings", color = CyanColor, fontSize = 28.sp)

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
                    "Every incoming transfer requires your approval. File contents are checked with SHA-256, and incomplete received files are removed.",
                    color = Color.White,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
                Text(
                    "Important: the current network connection is not encrypted. Send files only over a trusted private Wi-Fi network. PIN/QR pairing, encrypted transport, background transfers, resume, and Wi-Fi Direct are not available yet.",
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
