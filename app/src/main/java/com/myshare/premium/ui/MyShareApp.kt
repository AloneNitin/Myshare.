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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import com.myshare.premium.R
import com.myshare.premium.net.NearbyHolder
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

    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Settings", color = CyanColor, fontSize = 28.sp)
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = CardColor)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("This device", color = MutedColor, fontSize = 13.sp)
                Text(manager.deviceName, color = Color.White, fontSize = 18.sp)
            }
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = CardColor)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Transfer requirements", color = Color.White, fontSize = 16.sp)
                Text(
                    "Both phones currently need to be on the same Wi-Fi network or hotspot. Keep the Receive screen open during a transfer.",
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
                Text("Security status", color = Color.White, fontSize = 16.sp)
                Text(
                    "File integrity is checked with SHA-256. Network encryption and secure QR pairing are not implemented yet. Use a trusted private network only.",
                    color = MutedColor,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 7.dp)
                )
            }
        }
        Text("MyShare • Android", color = MutedColor, fontSize = 12.sp)
    }
}
