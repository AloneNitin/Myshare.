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
    // Wi-Fi Direct is optional hardware. Never crash devices that do not expose it.
    private val manager = app.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private val channel = manager?.initialize(app, Looper.getMainLooper(), null)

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
    private val mainHandler = android.os.Handler(Looper.getMainLooper())
    private var hostingTimeout: Runnable? = null
    @Volatile private var hostingRequested = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> requestPeers()
                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> requestConnectionInfo()
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val state = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1)
                    if (state == WifiP2pManager.WIFI_P2P_STATE_ENABLED) {
                        status.value = "Wi-Fi Direct enabled"
                    } else {
                        hostingTimeout?.let(mainHandler::removeCallbacks)
                        hostingTimeout = null
                        hostingRequested = false
                        connected.value = false
                        isGroupOwner.value = false
                        connectedHost.value = null
                        peers.clear()
                        status.value = "Turn on Wi-Fi to use Wi-Fi Direct"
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

    private fun registerReceiverIfNeeded(): Boolean {
        if (receiverRegistered) return true
        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        }
        return try {
            if (Build.VERSION.SDK_INT >= 33) {
                app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                app.registerReceiver(receiver, filter)
            }
            receiverRegistered = true
            true
        } catch (_: Exception) {
            status.value = "Could not monitor Wi-Fi Direct state. Restart MyShare and try again."
            false
        }
    }

    fun startHosting() {
        val wifiManager = manager
        val wifiChannel = channel
        if (wifiManager == null || wifiChannel == null) {
            status.value = "This device does not support Wi-Fi Direct."
            return
        }
        if (!hasPermission()) {
            status.value = "Allow Nearby devices permission first"
            return
        }
        if (!registerReceiverIfNeeded()) return
        if (hostingRequested) {
            status.value = "Wi-Fi Direct hosting is already starting or active."
            return
        }
        hostingTimeout?.let(mainHandler::removeCallbacks)
        hostingTimeout = null
        hostingRequested = true
        status.value = "Creating Wi-Fi Direct group…"
        try {
            wifiManager.createGroup(wifiChannel, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    // createGroup() only accepts the request; Android forms the group asynchronously.
                    status.value = "Host group request accepted. Waiting for Wi-Fi Direct connection details…"
                    connectedHost.value = null
                    connected.value = false
                    isGroupOwner.value = false
                    hostingTimeout?.let(mainHandler::removeCallbacks)
                    val timeout = Runnable {
                        if (hostingRequested && !connected.value) {
                            hostingRequested = false
                            status.value = "Wi-Fi Direct did not finish starting. Check Wi-Fi and try Receive again."
                        }
                    }
                    hostingTimeout = timeout
                    mainHandler.postDelayed(timeout, HOST_START_TIMEOUT_MS)
                }
                override fun onFailure(reason: Int) {
                    hostingTimeout?.let(mainHandler::removeCallbacks)
                    hostingTimeout = null
                    hostingRequested = false
                    status.value = "Could not create group (code $reason). Disconnect an old Wi-Fi Direct group and retry."
                }
            })
        } catch (_: SecurityException) {
            hostingTimeout?.let(mainHandler::removeCallbacks)
            hostingTimeout = null
            hostingRequested = false
            status.value = "Nearby devices permission is required"
        } catch (_: RuntimeException) {
            hostingTimeout?.let(mainHandler::removeCallbacks)
            hostingTimeout = null
            hostingRequested = false
            status.value = "Wi-Fi Direct could not start. Check that Wi-Fi is enabled and try again."
        }
    }

    fun discoverPeers() {
        val wifiManager = manager
        val wifiChannel = channel
        if (wifiManager == null || wifiChannel == null) {
            status.value = "This device does not support Wi-Fi Direct."
            return
        }
        if (!hasPermission()) {
            status.value = "Allow Nearby devices permission first"
            return
        }
        if (!registerReceiverIfNeeded()) return
        status.value = "Searching for Wi-Fi Direct hosts…"
        try {
            wifiManager.discoverPeers(wifiChannel, object : WifiP2pManager.ActionListener {
                override fun onSuccess() { status.value = "Searching for Wi-Fi Direct hosts…" }
                override fun onFailure(reason: Int) { status.value = "Discovery failed (code $reason)" }
            })
            requestPeers()
        } catch (_: SecurityException) {
            status.value = "Nearby devices permission is required"
        } catch (_: RuntimeException) {
            status.value = "Wi-Fi Direct search could not start. Check Wi-Fi and try again."
        }
    }

    private fun requestPeers() {
        if (!hasPermission()) return
        try {
            val wifiManager = manager ?: return
            val wifiChannel = channel ?: return
            wifiManager.requestPeers(wifiChannel) { list: WifiP2pDeviceList ->
                peers.clear()
                peers.addAll(list.deviceList.sortedBy { it.deviceName.lowercase() })
                if (peers.isEmpty()) status.value = "No Wi-Fi Direct hosts found yet"
            }
        } catch (_: SecurityException) {
            status.value = "Nearby devices permission is required"
        } catch (_: RuntimeException) {
            status.value = "Could not read nearby Wi-Fi Direct devices. Try searching again."
        }
    }

    fun connect(device: WifiP2pDevice) {
        val wifiManager = manager
        val wifiChannel = channel
        if (wifiManager == null || wifiChannel == null) {
            status.value = "This device does not support Wi-Fi Direct."
            return
        }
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
            wifiManager.connect(wifiChannel, config, object : WifiP2pManager.ActionListener {
                override fun onSuccess() { status.value = "Connection request sent to ${device.deviceName}" }
                override fun onFailure(reason: Int) { status.value = "Connection failed (code $reason)" }
            })
        } catch (_: SecurityException) {
            status.value = "Nearby devices permission is required"
        } catch (_: RuntimeException) {
            status.value = "Wi-Fi Direct connection could not start. Check both devices and retry."
        }
    }

    private fun requestConnectionInfo() {
        if (!hasPermission()) return
        try {
            val wifiManager = manager ?: return
            val wifiChannel = channel ?: return
            wifiManager.requestConnectionInfo(wifiChannel) { info: WifiP2pInfo ->
                if (!info.groupFormed) {
                    // Android may broadcast a temporary "not formed" state while createGroup()
                    // is still negotiating. Do not clear hostingRequested during that startup
                    // window, or a second Receive action can issue a duplicate createGroup().
                    val wasConnected = connected.value || isGroupOwner.value || connectedHost.value != null
                    connected.value = false
                    connectedHost.value = null
                    isGroupOwner.value = false
                    selectedPeer = null
                    // Once a previously formed group is actually lost, allow a clean retry.
                    if (wasConnected) {
                        hostingTimeout?.let(mainHandler::removeCallbacks)
                        hostingTimeout = null
                        hostingRequested = false
                        status.value = "Wi-Fi Direct group ended. Start Receive hosting again."
                    }
                    return@requestConnectionInfo
                }
                hostingTimeout?.let(mainHandler::removeCallbacks)
                hostingTimeout = null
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
        } catch (_: RuntimeException) {
            status.value = "Could not read Wi-Fi Direct connection details. Try again."
        }
    }

    fun disconnect() {
        val wifiManager = manager
        val wifiChannel = channel
        if (wifiManager == null || wifiChannel == null) {
            hostingRequested = false
            connected.value = false
            isGroupOwner.value = false
            connectedHost.value = null
            status.value = "Wi-Fi Direct is unavailable on this device."
            return
        }
        if (!hasPermission()) {
            status.value = "Allow Nearby devices permission first"
            return
        }
        hostingTimeout?.let(mainHandler::removeCallbacks)
        hostingTimeout = null
        try {
            wifiManager.removeGroup(wifiChannel, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    hostingRequested = false
                    connected.value = false
                    isGroupOwner.value = false
                    connectedHost.value = null
                    status.value = "Wi-Fi Direct disconnected"
                }
                override fun onFailure(reason: Int) {
                    hostingRequested = false
                    status.value = "Disconnect failed (code $reason)"
                }
            })
        } catch (_: SecurityException) {
            status.value = "Nearby devices permission is required"
        } catch (_: RuntimeException) {
            hostingRequested = false
            status.value = "Wi-Fi Direct disconnect failed. Turn Wi-Fi off and on, then retry."
        }
    }

    companion object {
        const val PORT = 8988
        private const val HOST_START_TIMEOUT_MS = 30_000L
    }
}

object WifiDirectHolder {
    @Volatile private var instance: WifiDirectController? = null
    fun get(context: Context): WifiDirectController =
        instance ?: synchronized(this) {
            instance ?: WifiDirectController(context.applicationContext).also { instance = it }
        }
}
