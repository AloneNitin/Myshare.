package com.myshare.premium.ui

import androidx.compose.material.icons.filled.Search

import androidx.compose.material3.FilterChip

import androidx.compose.material3.OutlinedTextFieldDefaults

import androidx.compose.ui.viewinterop.AndroidView

import android.webkit.WebViewClient

import android.webkit.WebView


import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
    val context = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var screen by rememberSaveable { mutableIntStateOf(SCREEN_HOME) }
    var pendingAction by rememberSaveable { mutableIntStateOf(0) }
    val nearbyPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.NEARBY_WIFI_DEVICES
    } else {
        Manifest.permission.ACCESS_FINE_LOCATION
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (pendingAction == 1) tab = 1
            if (pendingAction == 2) screen = SCREEN_RECEIVE
        } else {
            Toast.makeText(context, "Allow Nearby devices permission to discover and connect to phones.", Toast.LENGTH_LONG).show()
        }
        pendingAction = 0
    }
    fun beginNearbyAction(action: Int) {
        pendingAction = action
        if (androidx.core.content.ContextCompat.checkSelfPermission(context, nearbyPermission) == PackageManager.PERMISSION_GRANTED) {
            if (action == 1) tab = 1
            if (action == 2) screen = SCREEN_RECEIVE
            pendingAction = 0
        } else {
            permissionLauncher.launch(nearbyPermission)
        }
    }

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
                    onSend = { beginNearbyAction(1) },
                    onReceive = { beginNearbyAction(2) }
                )
                tab == 1 -> SendScreen(onBack = { tab = 0 })
                tab == 2 -> Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Transfer history", color = Color(0xFF172033), fontSize = 25.sp)
                    val records = HistoryStore.load(context)
                    if (records.isEmpty()) Text("No transfers yet", color = MutedColor)
                    else Text("${records.size} saved transfer record(s)", color = MutedColor)
                }
                else -> SettingsScreen()
            }
        }
    }
}

@Composable
fun HomeScreen(onSend: () -> Unit, onReceive: () -> Unit) {
    val context = LocalContext.current
    val manager = remember { NearbyHolder.get(context) }
    var search by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("All") }
    val videoQuery = when (category) {
        "Music" -> "popular music videos"
        "Gaming" -> "gaming videos"
        "Live" -> "live streams"
        "Trending" -> "trending videos India"
        else -> if (search.isBlank()) "popular videos India" else search
    }
    val target = "https://m.youtube.com/results?search_query=" +
        java.net.URLEncoder.encode(videoQuery, "UTF-8")

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Icon(Icons.Filled.Share, contentDescription = null, tint = CyanColor, modifier = Modifier.height(34.dp).width(34.dp))
                Column {
                    Text("MyShare", color = Color(0xFF101828), fontSize = 25.sp)
                    Text(manager.deviceName, color = MutedColor, fontSize = 12.sp)
                }
            }
            Text("SCAN  ⚙", color = CyanColor, fontSize = 14.sp)
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it; category = "All" },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search YouTube") },
            placeholder = { Text("Search YouTube videos…") },
            shape = RoundedCornerShape(28.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CyanColor,
                unfocusedBorderColor = Color(0xFFDCE5F2)
            )
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = onSend, modifier = Modifier.weight(1f).height(104.dp),
                shape = RoundedCornerShape(22.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF087CF0))
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.Send, contentDescription = null)
                    Text("SEND", fontSize = 18.sp)
                }
            }
            Button(
                onClick = onReceive, modifier = Modifier.weight(1f).height(104.dp),
                shape = RoundedCornerShape(22.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF5846E8))
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.Share, contentDescription = null)
                    Text("RECEIVE", fontSize = 18.sp)
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            listOf("Photos", "Videos", "Apps", "Files").forEach { item ->
                Card(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = CardColor)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 15.dp, horizontal = 3.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            when (item) { "Photos" -> "▧"; "Videos" -> "▶"; "Apps" -> "▣"; else -> "▰" },
                            color = CyanColor, fontSize = 23.sp
                        )
                        Text(item, color = Color(0xFF172033), fontSize = 12.sp)
                    }
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("YouTube", color = Color(0xFF172033), fontSize = 21.sp)
            Text("Watch in MyShare", color = MutedColor, fontSize = 11.sp)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf("All", "Music", "Gaming", "Live", "Trending").forEach { item ->
                FilterChip(
                    selected = category == item,
                    onClick = { category = item; search = "" },
                    label = { Text(item, fontSize = 11.sp) }
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth().height(520.dp),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFFF5F8FC))
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        webViewClient = WebViewClient()
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = true
                        settings.loadsImagesAutomatically = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        tag = target
                        loadUrl(target)
                    }
                },
                update = { view ->
                    if (view.tag != target) {
                        view.tag = target
                        view.loadUrl(target)
                    }
                }
            )
        }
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
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "PERSONALISE YOUR SHARE EXPERIENCE",
                color = MutedColor,
                fontSize = 10.sp,
                letterSpacing = 1.5.sp
            )
            Text("Settings", color = Color(0xFF172033), fontSize = 29.sp)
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
                Text(manager.deviceName, color = Color(0xFF172033), fontSize = 19.sp)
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
                    color = Color(0xFF172033),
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
                    color = Color(0xFF172033),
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
            Column(modifier = Modifier.padding(16.dp)) {
                Text("STORAGE", color = CyanColor, fontSize = 14.sp)
                Text(
                    "On Android 10 and newer, received files are saved in Downloads/MyShare. On older Android versions, files are saved in the app-specific Downloads/MyShare folder.",
                    color = Color(0xFF172033),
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
                    color = Color(0xFF172033),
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
