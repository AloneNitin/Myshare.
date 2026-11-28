package com.myshare.premium.net

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

data class NearbyDevice(val name: String, val address: InetAddress, val port: Int)

object NearbyHolder {
    @Volatile
    private var instance: NearbyManager? = null

    fun get(context: Context): NearbyManager =
        instance ?: synchronized(this) {
            instance ?: NearbyManager(context.applicationContext).also { instance = it }
        }
}

class NearbyManager(context: Context) {

    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val main = Handler(Looper.getMainLooper())

    val deviceName: String = clean(Build.MODEL ?: "Android")

    var receiving by mutableStateOf(false)
        private set
    var receiveFailed by mutableStateOf(false)
        private set
    var incoming by mutableStateOf<String?>(null)
        private set

    val devices = mutableStateListOf<NearbyDevice>()
    var searching by mutableStateOf(false)
        private set
    var searchFailed by mutableStateOf(false)
        private set
    var connectedTo by mutableStateOf<String?>(null)
        private set
    var connectFailed by mutableStateOf(false)
        private set

    @Volatile
    private var server: ServerSocket? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    @Volatile
    private var ownServiceName: String? = null

    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false

    // ---------- Receiving ----------

    fun startReceiving() {
        if (receiving) return
        receiving = true
        receiveFailed = false
        incoming = null
        thread(name = "myshare-server") {
            var mine: ServerSocket? = null
            try {
                val ss = ServerSocket(0)
                mine = ss
                if (!receiving) {
                    ss.close()
                    return@thread
                }
                server = ss
                registerService(ss.localPort)
                while (!ss.isClosed) {
                    val client = ss.accept()
                    thread(name = "myshare-client") { handleClient(client) }
                }
            } catch (e: Exception) {
                if (receiving && server === mine) {
                    main.post {
                        receiving = false
                        receiveFailed = true
                    }
                }
            }
        }
    }

    fun stopReceiving() {
        receiving = false
        try {
            server?.close()
        } catch (e: Exception) {
        }
        server = null
        registrationListener?.let {
            try {
                nsd.unregisterService(it)
            } catch (e: Exception) {
            }
        }
        registrationListener = null
        ownServiceName = null
    }

    private fun registerService(port: Int) {
        val info = NsdServiceInfo()
        info.serviceName = deviceName
        info.serviceType = SERVICE_TYPE
        info.setPort(port)
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                ownServiceName = serviceInfo.serviceName
            }

            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                main.post {
                    receiving = false
                    receiveFailed = true
                }
            }

            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
        }
        registrationListener = listener
        nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
    }

    private fun handleClient(client: Socket) {
        try {
            client.use { s ->
                s.soTimeout = 5000
                val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                val writer = PrintWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8), true)
                val line = readLimitedLine(reader) ?: return
                if (line.startsWith(HELLO)) {
                    writer.println(OK + deviceName)
                    val peer = clean(line.removePrefix(HELLO))
                    main.post { incoming = peer }
                }
            }
        } catch (e: Exception) {
        }
    }

    // ---------- Searching ----------

    fun startSearching() {
        if (searching) return
        devices.clear()
        searchFailed = false
        connectedTo = null
        connectFailed = false
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (serviceInfo.serviceName == ownServiceName) return
                synchronized(resolveQueue) { resolveQueue.addLast(serviceInfo) }
                resolveNext()
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                val lostName = serviceInfo.serviceName
                main.post { devices.removeAll { it.name == lostName } }
            }

            override fun onDiscoveryStopped(serviceType: String) {}

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                main.post {
                    searching = false
                    searchFailed = true
                }
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }
        discoveryListener = listener
        searching = true
        nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
    }

    fun stopSearching() {
        searching = false
        discoveryListener?.let {
            try {
                nsd.stopServiceDiscovery(it)
            } catch (e: Exception) {
            }
        }
        discoveryListener = null
        synchronized(resolveQueue) { resolveQueue.clear() }
    }

    @Suppress("DEPRECATION")
    private fun resolveNext() {
        val next = synchronized(resolveQueue) {
            if (resolving || resolveQueue.isEmpty()) {
                null
            } else {
                resolving = true
                resolveQueue.removeFirst()
            }
        } ?: return

        nsd.resolveService(next, object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                finishResolve()
            }

            override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                val address = serviceInfo.host
                if (address != null && serviceInfo.serviceName != ownServiceName) {
                    val device = NearbyDevice(serviceInfo.serviceName, address, serviceInfo.port)
                    main.post {
                        devices.removeAll { it.name == device.name }
                        devices.add(device)
                    }
                }
                finishResolve()
            }
        })
    }

    private fun finishResolve() {
        synchronized(resolveQueue) { resolving = false }
        resolveNext()
    }

    // ---------- Connection test ----------

    fun testConnection(device: NearbyDevice) {
        connectedTo = null
        connectFailed = false
        thread(name = "myshare-connect") {
            try {
                Socket().use { s ->
                    s.connect(InetSocketAddress(device.address, device.port), 5000)
                    s.soTimeout = 5000
                    val writer = PrintWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8), true)
                    val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                    writer.println(HELLO + deviceName)
                    val reply = readLimitedLine(reader)
                    if (reply != null && reply.startsWith(OK)) {
                        val peer = clean(reply.removePrefix(OK))
                        main.post { connectedTo = peer }
                    } else {
                        main.post { connectFailed = true }
                    }
                }
            } catch (e: Exception) {
                main.post { connectFailed = true }
            }
        }
    }

    // ---------- Helpers ----------

    private fun readLimitedLine(reader: BufferedReader): String? {
        val sb = StringBuilder()
        while (sb.length < 256) {
            val c = reader.read()
            if (c == -1) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(c.toChar())
        }
        return null
    }

    private fun clean(text: String): String =
        text.filter { !it.isISOControl() }.take(64)

    companion object {
        const val SERVICE_TYPE = "_myshare._tcp."
        const val HELLO = "MYSHARE_HELLO "
        const val OK = "MYSHARE_OK "
    }
}
