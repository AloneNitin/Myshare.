package com.myshare.premium.ui

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myshare.premium.R
import com.myshare.premium.data.HistoryEntry
import com.myshare.premium.data.HistoryStore
import com.myshare.premium.ui.theme.CardColor
import com.myshare.premium.ui.theme.CyanColor
import com.myshare.premium.ui.theme.MutedColor

private enum class HistoryFilter { ALL, SENT, RECEIVED }

private fun statusText(status: String): Int = when (status) {
    "DONE" -> R.string.history_status_done
    "CANCELLED" -> R.string.history_status_cancelled
    "REJECTED" -> R.string.history_status_declined
    "VERIFY_FAILED" -> R.string.history_status_verify
    "BUSY" -> R.string.history_status_busy
    else -> R.string.history_status_failed
}

@Composable
fun HistoryScreen() {
    val context = LocalContext.current
    var entries by remember { mutableStateOf(HistoryStore.load(context)) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(HistoryFilter.ALL) }
    var expandedTime by remember { mutableStateOf<Long?>(null) }
    var showClearDialog by remember { mutableStateOf(false) }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear transfer history?") },
            text = { Text("This removes transfer records only. Files already saved in Downloads will not be deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    HistoryStore.clear(context)
                    entries = emptyList()
                    expandedTime = null
                    showClearDialog = false
                }) { Text("Clear history", color = CyanColor) }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Cancel", color = MutedColor)
                }
            }
        )
    }

    val visibleEntries = entries.filter { entry ->
        val matchesDirection = when (filter) {
            HistoryFilter.ALL -> true
            HistoryFilter.SENT -> entry.direction == "sent"
            HistoryFilter.RECEIVED -> entry.direction == "received"
        }
        val term = query.trim()
        matchesDirection && (term.isEmpty() ||
            entry.firstName.contains(term, ignoreCase = true) ||
            entry.fileNames.any { it.contains(term, ignoreCase = true) } ||
            entry.peer.contains(term, ignoreCase = true) ||
            entry.status.contains(term, ignoreCase = true))
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(stringResource(R.string.history_title), color = CyanColor, fontSize = 26.sp)
                Text(
                    stringResource(R.string.history_summary, entries.size,
                        entries.count { it.status == "DONE" }),
                    color = MutedColor, fontSize = 12.sp
                )
            }
            if (entries.isNotEmpty()) {
                TextButton(onClick = { showClearDialog = true }) {
                    Text(stringResource(R.string.history_clear), color = MutedColor)
                }
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(stringResource(R.string.history_search)) }
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = filter == HistoryFilter.ALL,
                onClick = { filter = HistoryFilter.ALL },
                label = { Text(stringResource(R.string.history_filter_all)) })
            FilterChip(selected = filter == HistoryFilter.SENT,
                onClick = { filter = HistoryFilter.SENT },
                label = { Text(stringResource(R.string.history_filter_sent)) })
            FilterChip(selected = filter == HistoryFilter.RECEIVED,
                onClick = { filter = HistoryFilter.RECEIVED },
                label = { Text(stringResource(R.string.history_filter_received)) })
        }

        if (visibleEntries.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth().weight(1f),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = CardColor)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        if (entries.isEmpty()) "YOUR ACTIVITY" else "NO MATCHES",
                        color = CyanColor,
                        fontSize = 11.sp
                    )
                    Text(
                        text = if (entries.isEmpty()) stringResource(R.string.history_empty)
                        else stringResource(R.string.history_no_matches),
                        color = Color.White,
                        fontSize = 15.sp
                    )
                    Text(
                        "Completed and interrupted transfers will be listed here.",
                        color = MutedColor,
                        fontSize = 12.sp
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(visibleEntries, key = { it.time }) { entry ->
                    HistoryRow(
                        entry = entry,
                        expanded = expandedTime == entry.time,
                        onClick = { expandedTime = if (expandedTime == entry.time) null else entry.time },
                        onDelete = {
                            HistoryStore.remove(context, entry)
                            entries = HistoryStore.load(context)
                            if (expandedTime == entry.time) expandedTime = null
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(
    entry: HistoryEntry,
    expanded: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val title = if (entry.count > 1) {
        stringResource(R.string.history_file_more, entry.firstName, entry.count - 1)
    } else entry.firstName
    val who = if (entry.direction == "sent") {
        stringResource(R.string.history_sent_to, entry.peer)
    } else stringResource(R.string.history_received_from, entry.peer)
    val size = Formatter.formatFileSize(context, entry.totalBytes.coerceAtLeast(0L))
    val whenText = DateUtils.formatDateTime(
        context, entry.time,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH
    )
    val speed = if (entry.status == "DONE" && entry.durationMs > 0L) {
        Formatter.formatFileSize(context, entry.totalBytes.coerceAtLeast(0L) * 1000L /
            entry.durationMs.coerceAtLeast(1L))
    } else null

    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = CardColor)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = Color.White, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Surface(
                    color = if (entry.status == "DONE") CyanColor.copy(alpha = 0.13f)
                    else MutedColor.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(50.dp)
                ) {
                    Text(
                        stringResource(statusText(entry.status)),
                        color = if (entry.status == "DONE") CyanColor else MutedColor,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
            }
            Text(who, color = MutedColor, fontSize = 13.sp)
            Text(
                if (speed == null) stringResource(R.string.history_size_time, size,
                    (entry.durationMs.coerceAtLeast(0L) / 1000L).toInt())
                else stringResource(R.string.history_size_speed_time, size, speed,
                    (entry.durationMs / 1000L).toInt()),
                color = MutedColor, fontSize = 12.sp
            )
            Text(whenText, color = MutedColor, fontSize = 12.sp)
            if (expanded) {
                Text(stringResource(R.string.history_detail_files, entry.count),
                    color = Color.White, fontSize = 13.sp)
                entry.fileNames.forEach { fileName ->
                    Text("• $fileName", color = MutedColor, fontSize = 12.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(stringResource(R.string.history_detail_status, entry.status),
                    color = MutedColor, fontSize = 12.sp)
                TextButton(onClick = onDelete) {
                    Text(stringResource(R.string.history_delete_record), color = MutedColor)
                }
            }
        }
    }
}
