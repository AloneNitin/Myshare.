package com.myshare.premium.ui

import android.text.format.Formatter
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myshare.premium.R
import com.myshare.premium.service.ReceiveForegroundService
import com.myshare.premium.service.SendForegroundService
import com.myshare.premium.net.NearbyHolder
import com.myshare.premium.net.Outcome
import com.myshare.premium.net.Progress
import com.myshare.premium.net.SendItem
import com.myshare.premium.net.WifiDirectHolder
import com.myshare.premium.ui.theme.CardColor
import com.myshare.premium.ui.theme.CyanColor
import com.myshare.premium.ui.theme.MutedColor
import com.myshare.premium.ui.theme.VioletColor

private fun commonOutcome(outcome: Outcome): Int? = when (outcome) {
    Outcome.REJECTED -> R.string.outcome_rejected
    Outcome.FAILED -> R.string.outcome_failed
    Outcome.VERIFY_FAILED -> R.string.outcome_verify
    Outcome.CANCELLED -> R.string.outcome_cancelled
    Outcome.BUSY -> R.string.outcome_busy
    else -> null
}

@Composable
fun ProgressBlock(progress: Progress, onCancel: () -> Unit) {
    val context = LocalContext.current
    val fraction = if (progress.totalBytes > 0) {
        (progress.doneBytes.toFloat() / progress.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val secondsLeft = if (progress.bytesPerSec > 0) {
        ((progress.totalBytes - progress.doneBytes) / progress.bytesPerSec)
            .coerceIn(0L, 86400L).toInt()
    } else {
        0
    }
    Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Text(
            text = stringResource(
                R.string.transfer_progress,
                progress.fileName,
                progress.index + 1,
                progress.count
            ),
            color = Color.White,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            color = CyanColor
        )
        Text(
            text = stringResource(
                R.string.transfer_stats,
                Formatter.formatFileSize(context, progress.doneBytes),
                Formatter.formatFileSize(context, progress.totalBytes),
                Formatter.formatFileSize(context, progress.bytesPerSec),
                secondsLeft
            ),
            color = MutedColor,
            fontSize = 13.sp
        )
        TextButton(onClick = onCancel) {
            Text(stringResource(R.string.transfer_cancel), color = MutedColor)
        }
    }
}

@Composable
fun NearbyDevicesSection(files: List<PickedFile>) {
    val context = LocalContext.current
    val manager = remember { NearbyHolder.get(context) }
    val wifiDirect = remember { WifiDirectHolder.get(context) }
    val items = files.map { SendItem(it.uri, it.name, it.size) }

    // Start LAN discovery automatically when the send screen opens.
    DisposableEffect(manager) {
        manager.startSearching()
        onDispose { manager.stopSearching() }
    }

    Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Button(
            onClick = {
                manager.stopSearching()
                manager.startSearching()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = VioletColor)
        ) {
            Text(
                stringResource(
                    R.string.nearby_find
                )
            )
        }

        Text(
            text = if (items.isEmpty()) {
                "Choose files above first. Nearby device taps only test the connection."
            } else {
                "Select a nearby phone below to send over Wi-Fi, or connect using Wi-Fi Direct."
            },
            color = MutedColor,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 8.dp)
        )
        OutlinedButton(
            onClick = { wifiDirect.discoverPeers() },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        ) {
            Text("Find Wi-Fi Direct devices")
        }
        Text(wifiDirect.status.value, color = MutedColor, fontSize = 12.sp)
        wifiDirect.peers.forEach { peer ->
            Card(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).clickable { wifiDirect.connect(peer) },
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = CardColor)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(peer.deviceName.ifBlank { "Wi-Fi Direct device" }, color = Color.White)
                    Text("Tap to connect", color = MutedColor, fontSize = 12.sp)
                }
            }
        }
        wifiDirect.connectedHost.value?.let { host ->
            if (items.isNotEmpty()) {
                Button(
                    onClick = {
                        val sendIntent = Intent(context, SendForegroundService::class.java).apply {
                            action = SendForegroundService.ACTION_SEND
                            putExtra(SendForegroundService.EXTRA_DEVICE_NAME, host.name)
                            putExtra(SendForegroundService.EXTRA_DEVICE_ADDRESS, host.address.hostAddress)
                            putExtra(SendForegroundService.EXTRA_DEVICE_PORT, host.port)
                            putParcelableArrayListExtra(SendForegroundService.EXTRA_URIS, ArrayList(items.map { it.uri }))
                            putStringArrayListExtra(SendForegroundService.EXTRA_NAMES, ArrayList(items.map { it.name }))
                            putExtra(SendForegroundService.EXTRA_SIZES, items.map { it.size }.toLongArray())
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(sendIntent)
                        else context.startService(sendIntent)
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanColor)
                ) { Text("Send selected files via Wi-Fi Direct") }
            } else {
                Text("Connected to ${host.name}. Select files to send.", color = CyanColor, fontSize = 13.sp)
            }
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
                    .clickable(enabled = !manager.transferring) {
                        if (items.isEmpty()) {
                            manager.testConnection(device)
                        } else {
                            val sendIntent = Intent(context, SendForegroundService::class.java).apply {
                                action = SendForegroundService.ACTION_SEND
                                putExtra(SendForegroundService.EXTRA_DEVICE_NAME, device.name)
                                putExtra(SendForegroundService.EXTRA_DEVICE_ADDRESS, device.address.hostAddress)
                                putExtra(SendForegroundService.EXTRA_DEVICE_PORT, device.port)
                                putParcelableArrayListExtra(
                                    SendForegroundService.EXTRA_URIS,
                                    ArrayList(items.map { it.uri })
                                )
                                putStringArrayListExtra(
                                    SendForegroundService.EXTRA_NAMES,
                                    ArrayList(items.map { it.name })
                                )
                                putExtra(SendForegroundService.EXTRA_SIZES, items.map { it.size }.toLongArray())
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                context.startForegroundService(sendIntent)
                            } else {
                                context.startService(sendIntent)
                            }
                        }
                    },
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

        if (manager.transferring) {
            Text(
                stringResource(R.string.send_sending_to, manager.sendTargetName ?: ""),
                color = CyanColor,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
        manager.sendProgress?.let { progress ->
            ProgressBlock(progress) { manager.cancelTransfer() }
        }
        manager.sendError?.let { detail ->
            Text(
                text = "Transfer detail: $detail",
                color = Color(0xFFFFC36B),
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
        if (manager.sendOutcome == Outcome.DONE) {
            Text(
                stringResource(R.string.send_done, manager.sendTargetName ?: ""),
                color = CyanColor,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 12.dp)
            )
        } else {
            commonOutcome(manager.sendOutcome)?.let { res ->
                Text(
                    stringResource(res),
                    color = MutedColor,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 12.dp)
                )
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
    val wifiDirect = remember { WifiDirectHolder.get(context) }

    DisposableEffect(Unit) {
        val intent = Intent(context, ReceiveForegroundService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
        // The foreground service owns the receive socket and survives this screen.
        onDispose { }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        TextButton(onClick = onBack) {
            Text(stringResource(R.string.send_back), color = CyanColor)
        }
        Text(
            "RECEIVE PRIVATELY",
            color = MutedColor,
            fontSize = 11.sp,
            letterSpacing = 1.5.sp,
            modifier = Modifier.padding(top = 4.dp)
        )
        Text(
            text = stringResource(R.string.receive_title),
            color = Color.White,
            fontSize = 28.sp,
            modifier = Modifier.padding(top = 3.dp, bottom = 12.dp)
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = CardColor)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text(
                    text = stringResource(R.string.receive_name, manager.deviceName),
                    color = Color.White,
                    fontSize = 16.sp
                )
                Text(
                    text = when {
                        manager.receiveFailed -> "Receiver failed to start"
                        manager.receiveReady -> "Ready to receive files"
                        manager.receiving -> "Starting receiver… please wait"
                        else -> "Receiving is stopped"
                    },
                    color = if (manager.receiveReady) CyanColor else MutedColor,
                    fontSize = 14.sp
                )
                manager.receiveError?.let { error ->
                    Text(text = error, color = MutedColor, fontSize = 13.sp)
                }
                Text(
                    text = "Wi-Fi Direct: ${wifiDirect.status.value}",
                    color = MutedColor,
                    fontSize = 12.sp
                )
            }
        }
        if (manager.pairingCode.length != 64) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = CardColor)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("SECURE PAIRING REQUIRED", color = Color(0xFFFFC36B), fontSize = 13.sp)
                    Text(
                        "This phone is visible, but file transfers are blocked until both phones share the same secure pairing QR code. Open Settings, generate a QR on one phone, then scan it on the other.",
                        color = Color.White,
                        fontSize = 13.sp
                    )
                }
            }
        } else {
            Text(
                "Secure pairing is configured. The other phone must have the same pairing QR secret.",
                color = CyanColor,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 10.dp)
            )
        }
        manager.incoming?.let { peer ->
            Text(
                text = "Connection check from $peer. This is not a file request. The sender must select files and tap this phone to send them.",
                color = CyanColor,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
        if (!manager.receiving) {
            Button(
                onClick = {
                    val startIntent = Intent(context, ReceiveForegroundService::class.java)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(startIntent)
                    } else {
                        context.startService(startIntent)
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = VioletColor)
            ) {
                Text("Start receiving")
            }
        }

        manager.incomingRequest?.let { request ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = CardColor)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = stringResource(
                            R.string.receive_request,
                            request.senderName,
                            request.names.size,
                            Formatter.formatFileSize(context, request.sizes.sum())
                        ),
                        color = Color.White,
                        fontSize = 15.sp
                    )
                    request.names.take(5).forEach { name ->
                        Text(
                            text = name,
                            color = MutedColor,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    if (request.names.size > 5) {
                        Text(
                            text = stringResource(R.string.receive_more, request.names.size - 5),
                            color = MutedColor,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = { manager.respond(true) },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = CyanColor)
                        ) {
                            Text(stringResource(R.string.receive_accept))
                        }
                        OutlinedButton(
                            onClick = { manager.respond(false) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.receive_decline), color = Color.White)
                        }
                    }
                }
            }
        }

        manager.receiveProgress?.let { progress ->
            ProgressBlock(progress) { manager.cancelTransfer() }
        }
        if (manager.receiveOutcome == Outcome.DONE) {
            Text(
                text = stringResource(R.string.receive_done, manager.receiveSavedCount),
                color = CyanColor,
                fontSize = 15.sp,
                modifier = Modifier.padding(top = 12.dp)
            )
        } else {
            commonOutcome(manager.receiveOutcome)?.let { res ->
                Text(
                    text = stringResource(res),
                    color = MutedColor,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 12.dp)
                )
            }
        }

        if (manager.receiving) {
            TextButton(
                onClick = {
                    context.startService(
                        Intent(context, ReceiveForegroundService::class.java)
                            .setAction(ReceiveForegroundService.ACTION_STOP)
                    )
                    onBack()
                },
                modifier = Modifier.padding(top = 12.dp)
            ) {
                Text("Stop receiving", color = MutedColor)
            }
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
