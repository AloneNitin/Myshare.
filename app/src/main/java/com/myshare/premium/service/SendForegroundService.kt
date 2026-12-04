package com.myshare.premium.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.myshare.premium.MainActivity
import com.myshare.premium.net.NearbyDevice
import com.myshare.premium.net.NearbyHolder
import com.myshare.premium.net.SendItem
import java.net.InetAddress

class SendForegroundService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var monitoring = false

    private val monitor = object : Runnable {
        override fun run() {
            val manager = NearbyHolder.get(applicationContext)
            if (!manager.transferring) {
                updateNotification("Transfer finished. Open MyShare to see the result.")
                monitoring = false
                stopForeground(STOP_FOREGROUND_DETACH)
                stopSelf()
            } else {
                handler.postDelayed(this, 700L)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            NearbyHolder.get(applicationContext).cancelTransfer()
            handler.removeCallbacks(monitor)
            monitoring = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        startAsForeground("Preparing file transfer…")
        if (intent?.action != ACTION_SEND) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            val name = intent.getStringExtra(EXTRA_DEVICE_NAME) ?: throw IllegalArgumentException("Missing device name")
            val address = intent.getStringExtra(EXTRA_DEVICE_ADDRESS) ?: throw IllegalArgumentException("Missing device address")
            val port = intent.getIntExtra(EXTRA_DEVICE_PORT, -1)
            val uris = intent.getParcelableArrayListExtra<Uri>(EXTRA_URIS)
                ?: throw IllegalArgumentException("Missing selected files")
            val names = intent.getStringArrayListExtra(EXTRA_NAMES)
                ?: throw IllegalArgumentException("Missing file names")
            val sizes = intent.getLongArrayExtra(EXTRA_SIZES)
                ?: throw IllegalArgumentException("Missing file sizes")
            if (port !in 1..65535 || uris.isEmpty() || uris.size != names.size || uris.size != sizes.size) {
                throw IllegalArgumentException("Invalid transfer details")
            }
            val device = NearbyDevice(name, InetAddress.getByName(address), port)
            val files = uris.indices.map { i -> SendItem(uris[i], names[i], sizes[i]) }
            NearbyHolder.get(applicationContext).sendFiles(device, files)
            updateNotification("Sending files to $name…")
            if (!monitoring) {
                monitoring = true
                handler.post(monitor)
            }
        } catch (e: Exception) {
            updateNotification("Could not start transfer. Open MyShare and try again.")
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(monitor)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startAsForeground(message: String) {
        val notification = buildNotification(message)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(message))
    }

    private fun buildNotification(message: String): Notification {
        val openApp = PendingIntent.getActivity(
            this, 11, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 12, Intent(this, SendForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder.setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("MyShare file transfer")
            .setContentText(message)
            .setContentIntent(openApp)
            .setOngoing(message.contains("Preparing") || message.contains("Sending"))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", stop)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "MyShare sending", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Shows when MyShare is sending files in the background."
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    companion object {
        const val ACTION_SEND = "com.myshare.premium.action.SEND"
        const val ACTION_STOP = "com.myshare.premium.action.STOP_SENDING"
        const val EXTRA_DEVICE_NAME = "device_name"
        const val EXTRA_DEVICE_ADDRESS = "device_address"
        const val EXTRA_DEVICE_PORT = "device_port"
        const val EXTRA_URIS = "file_uris"
        const val EXTRA_NAMES = "file_names"
        const val EXTRA_SIZES = "file_sizes"
        private const val CHANNEL_ID = "myshare_sending"
        private const val NOTIFICATION_ID = 2402
    }
}
