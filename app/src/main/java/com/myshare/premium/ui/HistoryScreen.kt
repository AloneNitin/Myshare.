package com.myshare.premium.ui

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.history_title),
                color = CyanColor,
                fontSize = 26.sp
            )
            if (entries.isNotEmpty()) {
                TextButton(onClick = {
                    HistoryStore.clear(context)
                    entries = emptyList()
                }) {
                    Text(stringResource(R.string.history_clear), color = MutedColor)
                }
            }
        }

        if (entries.isEmpty()) {
            Text(
                text = stringResource(R.string.history_empty),
                color = MutedColor,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 16.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier.padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(entries) { entry -> HistoryRow(entry) }
            }
        }
    }
}

@Composable
private fun HistoryRow(entry: HistoryEntry) {
    val context = LocalContext.current
    val title = if (entry.count > 1) {
        stringResource(R.string.history_file_more, entry.firstName, entry.count - 1)
    } else {
        entry.firstName
    }
    val who = if (entry.direction == "sent") {
        stringResource(R.string.history_sent_to, entry.peer)
    } else {
        stringResource(R.string.history_received_from, entry.peer)
    }
    val seconds = (entry.durationMs / 1000L).toInt()
    val sizeTime = stringResource(
        R.string.history_size_time,
        Formatter.formatFileSize(context, entry.totalBytes),
        seconds
    )
    val whenText = DateUtils.formatDateTime(
        context,
        entry.time,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH
    )
    val speed = if (entry.status == "DONE" && entry.durationMs > 0L) {
        stringResource(
            R.string.history_speed,
            Formatter.formatFileSize(context, entry.totalBytes * 1000L / entry.durationMs)
        )
    } else {
        ""
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = CardColor)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = title,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(text = who, color = MutedColor, fontSize = 13.sp)
            Text(
                text = stringResource(statusText(entry.status)),
                color = if (entry.status == "DONE") CyanColor else MutedColor,
                fontSize = 13.sp
            )
            Text(
                text = if (speed.isEmpty()) sizeTime else "$sizeTime, $speed",
                color = MutedColor,
                fontSize = 12.sp
            )
            Text(text = whenText, color = MutedColor, fontSize = 12.sp)
        }
    }
}
