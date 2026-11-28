package com.myshare.premium.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myshare.premium.R
import com.myshare.premium.ui.theme.CardColor
import com.myshare.premium.ui.theme.CyanColor
import com.myshare.premium.ui.theme.MutedColor
import com.myshare.premium.ui.theme.VioletColor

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
    var showSend by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = showSend) { showSend = false }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = CardColor) {
                tabs.forEachIndexed { index, item ->
                    NavigationBarItem(
                        selected = tab == index,
                        onClick = {
                            tab = index
                            showSend = false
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
        Box(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            when (tab) {
                0 -> if (showSend) {
                    SendScreen(onBack = { showSend = false })
                } else {
                    HomeScreen(onSend = { showSend = true })
                }
                1 -> ComingSoonScreen(R.string.tab_files)
                2 -> ComingSoonScreen(R.string.tab_history)
                else -> ComingSoonScreen(R.string.tab_settings)
            }
        }
    }
}

@Composable
fun HomeScreen(onSend: () -> Unit) {
    var message by remember { mutableStateOf("") }
    val receiveMsg = stringResource(R.string.receive_not_built)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.app_name),
            color = CyanColor,
            fontSize = 30.sp
        )
        Text(
            text = stringResource(R.string.home_tagline),
            color = MutedColor,
            fontSize = 14.sp,
            modifier = Modifier.padding(top = 8.dp, bottom = 32.dp)
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onSend,
                modifier = Modifier
                    .weight(1f)
                    .height(56.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CyanColor)
            ) {
                Icon(Icons.Filled.Send, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.home_send))
            }
            Spacer(Modifier.width(16.dp))
            Button(
                onClick = { message = receiveMsg },
                modifier = Modifier
                    .weight(1f)
                    .height(56.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = VioletColor)
            ) {
                Icon(Icons.Filled.Share, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.home_receive))
            }
        }
        Text(
            text = message,
            color = MutedColor,
            fontSize = 14.sp,
            modifier = Modifier.padding(top = 24.dp)
        )
    }
}

@Composable
fun ComingSoonScreen(titleRes: Int) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(titleRes),
            color = CyanColor,
            fontSize = 26.sp
        )
        Text(
            text = stringResource(R.string.coming_soon),
            color = MutedColor,
            fontSize = 16.sp,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}
