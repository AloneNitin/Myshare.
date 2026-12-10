package com.myshare.premium.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.myshare.premium.MainActivity
import com.myshare.premium.net.NearbyHolder
import com.myshare.premium.net.WifiDirectHolder
import com.myshare.premium.net.Outcome

class ReceiveForegroundService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var lastNotificationText: String? = null

    private val monitor = object : Runnable {
        override fun run() {
            val manager = NearbyHolder.get(applicationContext)
            val request = manager.incomingRequest
            val progress = manager.receiveProgress
            val message = when {
                manager.receiveFailed -> manager.receiveError ?: "Could not start receiving. Open MyShare and try again."
                request != null -> "Request from ${request.senderName} • waiting for approval"
                progress != null -> {
                    val percent = if (progress.totalBytes > 0L) {
                        ((progress.doneBytes * 100L) / progress.totalBytes).coerceIn(0L, 100L)
                    } else 0L
                    "File ${progress.index + 1}/${progress.count}: ${progress.fileName} • $percent% • ${formatRate(progress.bytesPerSec)}"
                }
                manager.receiveOutcome == Outcome.DONE ->
                    "Received ${manager.receiveSavedCount} file(s) successfully."
                manager.receiveOutcome == Outcome.VERIFY_FAILED ->
                    "A file failed its integrity check. Please retry."
                manager.receiveOutcome == Outcome.REJECTED ->
                    "The incoming transfer was declined."
                manager.receiveOutcome == Outcome.CANCELLED ->
                    "The incoming transfer was cancelled."
                manager.receiveOutcome == Outcome.BUSY ->
                    "Another transfer is already active."
                manager.receiveOutcome == Outcome.FAILED ->
                    "Receiving failed. Reopen MyShare and try again."
                else -> "Nearby devices can send files while receiving is active."
            }
            val title = when {
                manager.receiveFailed -> "MyShare could not start receiving"
                progress != null -> "Receiving with MyShare"
                manager.receiveOutcome == Outcome.DONE -> "MyShare receive complete"
                manager.receiveOutcome == Outcome.FAILED || manager.receiveOutcome == Outcome.VERIFY_FAILED -> "MyShare receive failed"
                else -> "MyShare is ready to receive"
            }
            if (message != lastNotificationText) {
                lastNotificationText = message
                getSystemService(NotificationManager::class.java).notify(
                    NOTIFICATION_ID,
                    buildNotification(title, message)
                )
            }
            handler.postDelayed(this, 700L)
        }
    }
    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopReceivingAndSelf()
            return START_NOT_STICKY
        }
        lastNotificationText = null
        val notification = buildNotification()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        NearbyHolder.get(applicationContext).startReceiving()
        WifiDirectHolder.get(applicationContext).startHosting()
        handler.removeCallbacks(monitor)
        handler.post(monitor)
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(monitor)
        NearbyHolder.get(applicationContext).stopReceiving()
        WifiDirectHolder.get(applicationContext).disconnect()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun stopReceivingAndSelf() {
        handler.removeCallbacks(monitor)
        NearbyHolder.get(applicationContext).stopReceiving()
        WifiDirectHolder.get(applicationContext).disconnect()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildNotification(title: String = "MyShare is ready to receive", message: String = "Nearby devices can send files while receiving is active."): Notification {
        val openApp = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 2, Intent(this, ReceiveForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder.setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(message)
            .setContentIntent(openApp)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stop)
            .build()
    }

    private fun formatRate(bytesPerSecond: Long): String {
        val kb = bytesPerSecond / 1024L
        return if (kb >= 1024L) "${kb / 1024L} MB/s" else "${kb} KB/s"
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "MyShare receiving", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Shows when MyShare is listening for incoming file transfers."
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    companion object {
        const val ACTION_STOP = "com.myshare.premium.action.STOP_RECEIVING"
        private const val CHANNEL_ID = "myshare_receiving"
        private const val NOTIFICATION_ID = 2401
    }
}
