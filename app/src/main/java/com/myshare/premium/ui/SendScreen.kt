package com.myshare.premium.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myshare.premium.R
import com.myshare.premium.net.NearbyHolder
import com.myshare.premium.ui.theme.CardColor
import com.myshare.premium.ui.theme.CyanColor
import com.myshare.premium.ui.theme.MutedColor

data class PickedFile(val uri: Uri, val name: String, val size: Long)

fun queryFile(context: Context, uri: Uri): PickedFile {
    var name = "file"
    var size = 0L
    context.contentResolver.query(uri, null, null, null, null)?.use { c ->
        val nameIndex = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val sizeIndex = c.getColumnIndex(OpenableColumns.SIZE)
        if (c.moveToFirst()) {
            if (nameIndex >= 0) name = c.getString(nameIndex) ?: "file"
            if (sizeIndex >= 0 && !c.isNull(sizeIndex)) size = c.getLong(sizeIndex)
        }
    }
    return PickedFile(uri, name, size)
}

@Composable
fun SendScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var files by remember { mutableStateOf(listOf<PickedFile>()) }
    val nearbyManager = remember { NearbyHolder.get(context) }

    DisposableEffect(nearbyManager) {
        onDispose { nearbyManager.stopSearching() }
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val added = uris.map { uri ->
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
            }
            queryFile(context, uri)
        }
        files = (files + added).distinctBy { it.uri }
    }

    val totalText = Formatter.formatFileSize(context, files.sumOf { it.size })

    // Keep the entire send workflow in one lazy scroll container. Previously only
    // the selected-file list scrolled, leaving device discovery and send controls
    // below the viewport on shorter phones.
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = onBack) {
                        Text(stringResource(R.string.send_back), color = CyanColor)
                    }
                    if (files.isNotEmpty()) {
                        TextButton(onClick = { files = emptyList() }) {
                            Text(stringResource(R.string.send_clear), color = MutedColor)
                        }
                    }
                }

                Text(
                    "CHOOSE WHAT TO SHARE",
                    color = MutedColor,
                    fontSize = 11.sp,
                    letterSpacing = 1.5.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
                Text(
                    text = stringResource(R.string.send_title),
                    color = androidx.compose.ui.graphics.Color(0xFF172033),
                    fontSize = 28.sp,
                    modifier = Modifier.padding(top = 3.dp, bottom = 6.dp)
                )
                Text(
                    "Photos, videos and documents stay in their original quality.",
                    color = MutedColor,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(bottom = 12.dp)
                )

                Button(
                    onClick = { launcher.launch(arrayOf("*/*")) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanColor)
                ) {
                    Text(stringResource(R.string.send_choose))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(onClick = { launcher.launch(arrayOf("image/*")) }, modifier = Modifier.weight(1f)) { Text("Photos") }
                    OutlinedButton(onClick = { launcher.launch(arrayOf("video/*")) }, modifier = Modifier.weight(1f)) { Text("Videos") }
                    OutlinedButton(onClick = { launcher.launch(arrayOf("audio/*")) }, modifier = Modifier.weight(1f)) { Text("Music") }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = { launcher.launch(arrayOf("application/vnd.android.package-archive")) },
                        modifier = Modifier.weight(1f)
                    ) { Text("Apps / APK") }
                    OutlinedButton(
                        onClick = { launcher.launch(arrayOf("application/pdf", "text/plain", "text/csv", "application/msword", "application/rtf", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.openxmlformats-officedocument.presentationml.presentation")) },
                        modifier = Modifier.weight(1f)
                    ) { Text("Documents") }
                }

                Text(
                    text = if (files.isEmpty()) {
                        stringResource(R.string.send_empty)
                    } else {
                        stringResource(R.string.send_selected, files.size, totalText)
                    },
                    color = MutedColor,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            }
        }

        items(files, key = { it.uri.toString() }) { file ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = CardColor)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = file.name,
                            color = androidx.compose.ui.graphics.Color(0xFF172033),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            files = files.filterNot { it.uri == file.uri }
                        }) {
                            Text("Remove", color = MutedColor, fontSize = 12.sp)
                        }
                    }
                    Text(
                        text = Formatter.formatFileSize(context, file.size),
                        color = MutedColor,
                        fontSize = 12.sp
                    )
                }
            }
        }

        item {
            SecurePairingCard(nearbyManager)
        }

        item {
            NearbyDevicesSection(files)
        }

        item {
            Text(
                text = stringResource(R.string.send_note),
                color = MutedColor,
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 20.dp, top = 4.dp)
            )
        }
    }
}
