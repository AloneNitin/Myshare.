package com.myshare.premium.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myshare.premium.R
import com.myshare.premium.net.NearbyHolder
import com.myshare.premium.ui.theme.CardColor
import com.myshare.premium.ui.theme.CyanColor
import com.myshare.premium.ui.theme.MutedColor
import com.myshare.premium.ui.theme.VioletColor

@Composable
fun NearbyDevicesSection() {
    val context = LocalContext.current
    val manager = remember { NearbyHolder.get(context) }

    DisposableEffect(Unit) {
        onDispose { manager.stopSearching() }
    }

    Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Button(
            onClick = {
                if (manager.searching) manager.stopSearching() else manager.startSearching()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = VioletColor)
        ) {
            Text(
                stringResource(
                    if (manager.searching) R.string.nearby_stop else R.string.nearby_find
                )
            )
        }

        if (manager.searchFailed) {
            Text(
                stringResource(R.string.nearby_search_failed),
                color = MutedColor,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
        } else if (manager.searching) {
            Text(
                stringResource(
                    if (manager.devices.isEmpty()) R.string.nearby_none else R.string.nearby_tap
                ),
                color = MutedColor,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        manager.devices.forEach { device ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .clickable { manager.testConnection(device) },
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = CardColor)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(text = device.name, color = Color.White)
                    Text(
                        text = device.address.hostAddress ?: "",
                        color = MutedColor,
                        fontSize = 12.sp
                    )
                }
            }
        }

        manager.connectedTo?.let { peer ->
            Text(
                stringResource(R.string.nearby_connected, peer),
                color = CyanColor,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
        if (manager.connectFailed) {
            Text(
                stringResource(R.string.nearby_failed),
                color = MutedColor,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

@Composable
fun ReceiveScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val manager = remember { NearbyHolder.get(context) }

    DisposableEffect(Unit) {
        manager.startReceiving()
        onDispose { manager.stopReceiving() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        TextButton(onClick = onBack) {
            Text(stringResource(R.string.send_back), color = CyanColor)
        }
        Text(
            text = stringResource(R.string.receive_title),
            color = CyanColor,
            fontSize = 26.sp,
            modifier = Modifier.padding(vertical = 8.dp)
        )
        Text(
            text = stringResource(R.string.receive_name, manager.deviceName),
            color = Color.White,
            fontSize = 16.sp
        )
        Text(
            text = stringResource(
                if (manager.receiveFailed) R.string.receive_failed else R.string.receive_waiting
            ),
            color = MutedColor,
            fontSize = 14.sp,
            modifier = Modifier.padding(top = 12.dp)
        )
        manager.incoming?.let { peer ->
            Text(
                text = stringResource(R.string.receive_incoming, peer),
                color = CyanColor,
                fontSize = 16.sp,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
        Text(
            text = stringResource(R.string.receive_hint),
            color = MutedColor,
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 24.dp)
        )
        Text(
            text = stringResource(R.string.receive_note),
            color = MutedColor,
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}
