package com.myshare.premium.ui

import android.text.format.Formatter
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.myshare.premium.R
import com.myshare.premium.service.ReceiveForegroundService
import com.myshare.premium.service.SendForegroundService
import com.myshare.premium.net.NearbyHolder
import com.myshare.premium.net.NearbyManager
import com.myshare.premium.net.Outcome
import com.myshare.premium.net.Progress
import com.myshare.premium.net.SendItem
import com.myshare.premium.net.WifiDirectHolder
import com.myshare.premium.ui.theme.CardColor
import com.myshare.premium.ui.theme.CyanColor
import com.myshare.premium.ui.theme.MutedColor
import com.myshare.premium.ui.theme.VioletColor


private fun pairingQrBitmap(value: String): Bitmap? = try {
    val size = 360
    val matrix = QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, size, size)
    Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { bitmap ->
        for (x in 0 until size) for (y in 0 until size) {
            bitmap.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        }
    }
} catch (_: Exception) { null }

@Composable
fun SecurePairingCard(manager: NearbyManager) {
    val context = LocalContext.current
    var message by remember { androidx.compose.runtime.mutableStateOf("") }
    var showQr by remember { androidx.compose.runtime.mutableStateOf(false) }
    val paired = manager.pairingCode.length == 64
    val qr = remember(manager.pairingCode, showQr) {
        if (showQr && paired) pairingQrBitmap("MYSHARE_PAIR_V1:" + manager.pairingCode) else null
    }
    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CardColor)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(if (paired) "SECURE PAIRING READY" else "OPTIONAL QR CONNECTION", color = CyanColor, fontSize = 11.sp)
                    Text(
                        if (paired) "Scan once to pair another phone."
                        else "QR is an optional connection shortcut.",
                        color = MutedColor, fontSize = 11.sp
                    )
                }
                TextButton(onClick = {
                    val options = GmsBarcodeScannerOptions.Builder()
                        .setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
                    GmsBarcodeScanning.getClient(context, options).startScan()
                        .addOnSuccessListener { barcode ->
                            val raw = barcode.rawValue.orEmpty()
                            val secret = raw.removePrefix("MYSHARE_PAIR_V1:")
                            message = if (raw.startsWith("MYSHARE_PAIR_V1:") && manager.updatePairingCode(secret)) {
                                showQr = false
                                "Secure pairing saved."
                            } else "This is not a valid MyShare pairing QR."
                        }
                        .addOnFailureListener { message = "QR scan cancelled or unavailable. Try again." }
                }) { Text("Scan QR", color = VioletColor, fontSize = 13.sp) }
                TextButton(onClick = {
                    try {
                        if (!paired) manager.generatePairingCode()
                        showQr = !showQr
                        message = if (showQr) "Show this QR to the trusted phone." else ""
                    } catch (_: Exception) {
                        message = "Could not create a secure QR on this phone."
                    }
                }) { Text(if (showQr) "Hide QR" else "My QR", color = VioletColor, fontSize = 13.sp) }
            }
            if (qr != null) {
                Image(
                    bitmap = qr.asImageBitmap(),
                    contentDescription = "MyShare secure pairing QR",
                    modifier = Modifier.align(Alignment.CenterHorizontally).height(170.dp).fillMaxWidth(),
                    contentScale = ContentScale.Fit
                )
            }
            if (message.isNotBlank()) Text(message, color = MutedColor, fontSize = 11.sp)
        }
    }
}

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
            color = Color(0xFF172033),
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
        Text("Searching nearby MyShare phones automatically over Wi-Fi or hotspot.", color = MutedColor, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))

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
                    Text(text = device.name, color = Color(0xFF172033))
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
            color = Color(0xFF172033),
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
                    color = Color(0xFF172033),
                    fontSize = 16.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (manager.receiving && !manager.receiveReady && !manager.receiveFailed) {
                        androidx.compose.material3.CircularProgressIndicator(
                            modifier = Modifier.height(34.dp),
                            color = CyanColor,
                            strokeWidth = 3.dp
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                manager.receiveFailed -> "Receiver failed to start"
                                manager.receiveReady -> "Ready to receive"
                                manager.receiving -> "Searching for sender…"
                                else -> "Tap Receive to get ready"
                            },
                            color = if (manager.receiveReady) CyanColor else Color(0xFF172033),
                            fontSize = 16.sp
                        )
                        Text(
                            text = when {
                                manager.receiveReady -> "Keep this screen open. Nearby phones can now find you."
                                manager.receiving -> "Keep Wi-Fi on. MyShare is making your phone discoverable."
                                else -> "MyShare will prepare your phone automatically."
                            },
                            color = MutedColor,
                            fontSize = 12.sp
                        )
                    }
                }
                manager.receiveError?.let { error ->
                    Text(text = error, color = MutedColor, fontSize = 13.sp)
                }
            }
        }
        SecurePairingCard(manager)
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
                        color = Color(0xFF172033),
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
                            Text(stringResource(R.string.receive_decline), color = Color(0xFF172033))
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
