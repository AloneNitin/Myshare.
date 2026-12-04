package com.myshare.premium.net

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pDeviceList
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Looper
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import java.net.InetAddress

/**
 * Wi-Fi Direct host/client coordinator. File payloads continue to use the
 * existing authenticated, encrypted TCP protocol on PORT.
 */
class WifiDirectController(context: Context) {
    private val app = context.applicationContext
    private val manager = app.getSystemService(Context.WIFI_P2P_SERVICE) as WifiP2pManager
    private val channel = manager.initialize(app, Looper.getMainLooper(), null)

    val peers = mutableStateListOf<WifiP2pDevice>()
    var status = mutableStateOf("Wi-Fi Direct is ready")
        private set
    var isGroupOwner = mutableStateOf(false)
        private set
    var connectedHost = mutableStateOf<NearbyDevice?>(null)
        private set
    var connected = mutableStateOf(false)
        private set

    private var selectedPeer: WifiP2pDevice? = null
    private var receiverRegistered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> requestPeers()
                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> requestConnectionInfo()
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val state = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1)
                    status.value = if (state == WifiP2pManager.WIFI_P2P_STATE_ENABLED) {
                        "Wi-Fi Direct enabled"
                    } else {
                        "Turn on Wi-Fi to use Wi-Fi Direct"
                    }
                }
            }
        }
    }

    private fun hasPermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
        return app.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun registerReceiverIfNeeded() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            app.registerReceiver(receiver, filter)
        }
        receiverRegistered = true
    }

    fun startHosting() {
        if (!hasPermission()) {
            status.value = "Allow Nearby devices permission first"
            return
        }
        registerReceiverIfNeeded()
        status.value = "Creating Wi-Fi Direct group…"
        try {
            manager.createGroup(channel, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    status.value = "Host group created. Keep Receive open while the sender connects."
                    isGroupOwner.value = true
                    connectedHost.value = null
                    connected.value = false
                }
                override fun onFailure(reason: Int) {
                    status.value = "Could not create group (code $reason). Disconnect an old Wi-Fi Direct group and retry."
                }
            })
        } catch (_: SecurityException) {
            status.value = "Nearby devices permission is required"
        }
    }

    fun discoverPeers() {
        if (!hasPermission()) {
            status.value = "Allow Nearby devices permission first"
            return
        }
        registerReceiverIfNeeded()
        status.value = "Searching for Wi-Fi Direct hosts…"
        try {
            manager.discoverPeers(channel, object : WifiP2pManager.ActionListener {
                override fun onSuccess() { status.value = "Searching for Wi-Fi Direct hosts…" }
                override fun onFailure(reason: Int) { status.value = "Discovery failed (code $reason)" }
            })
            requestPeers()
        } catch (_: SecurityException) {
            status.value = "Nearby devices permission is required"
        }
    }

    private fun requestPeers() {
        if (!hasPermission()) return
        try {
            manager.requestPeers(channel) { list: WifiP2pDeviceList ->
                peers.clear()
                peers.addAll(list.deviceList.sortedBy { it.deviceName.lowercase() })
                if (peers.isEmpty()) status.value = "No Wi-Fi Direct hosts found yet"
            }
        } catch (_: SecurityException) {
            status.value = "Nearby devices permission is required"
        }
    }

    fun connect(device: WifiP2pDevice) {
        if (!hasPermission()) {
            status.value = "Allow Nearby devices permission first"
            return
        }
        selectedPeer = device
        status.value = "Connecting to ${device.deviceName}…"
        val config = WifiP2pConfig().apply {
            deviceAddress = device.deviceAddress
            groupOwnerIntent = 0
        }
        try {
            manager.connect(channel, config, object : WifiP2pManager.ActionListener {
                override fun onSuccess() { status.value = "Connection request sent to ${device.deviceName}" }
                override fun onFailure(reason: Int) { status.value = "Connection failed (code $reason)" }
            })
        } catch (_: SecurityException) {
            status.value = "Nearby devices permission is required"
        }
    }

    private fun requestConnectionInfo() {
        if (!hasPermission()) return
        try {
            manager.requestConnectionInfo(channel) { info: WifiP2pInfo ->
                if (!info.groupFormed) {
                    connected.value = false
                    connectedHost.value = null
                    isGroupOwner.value = false
                    return@requestConnectionInfo
                }
                connected.value = true
                isGroupOwner.value = info.isGroupOwner
                if (info.isGroupOwner) {
                    connectedHost.value = null
                    status.value = "This phone is the Wi-Fi Direct host. Receive files from the connected sender."
                } else {
                    val address = info.groupOwnerAddress
                    connectedHost.value = address?.let {
                        NearbyDevice(selectedPeer?.deviceName ?: "Wi-Fi Direct host", it, PORT)
                    }
                    status.value = if (connectedHost.value != null) {
                        "Connected to host. Select it below to send securely."
                    } else {
                        "Connected, waiting for host network details…"
                    }
                }
            }
        } catch (_: SecurityException) {
            status.value = "Nearby devices permission is required"
        }
    }

    fun disconnect() {
        if (!hasPermission()) return
        try {
            manager.removeGroup(channel, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    connected.value = false
                    isGroupOwner.value = false
                    connectedHost.value = null
                    status.value = "Wi-Fi Direct disconnected"
                }
                override fun onFailure(reason: Int) {
                    status.value = "Disconnect failed (code $reason)"
                }
            })
        } catch (_: SecurityException) {
            status.value = "Nearby devices permission is required"
        }
    }

    companion object {
        const val PORT = 8988
    }
}

object WifiDirectHolder {
    @Volatile private var instance: WifiDirectController? = null
    fun get(context: Context): WifiDirectController =
        instance ?: synchronized(this) {
            instance ?: WifiDirectController(context.applicationContext).also { instance = it }
        }
}
