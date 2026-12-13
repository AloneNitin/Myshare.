package com.myshare.premium.net

import android.content.ContentValues
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.myshare.premium.data.HistoryEntry
import com.myshare.premium.data.HistoryStore
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.SecretKey
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

data class NearbyDevice(val name: String, val address: InetAddress, val port: Int)

data class SendItem(val uri: Uri, val name: String, val size: Long)

data class IncomingRequest(
    val senderName: String,
    val names: List<String>,
    val sizes: List<Long>,
    val decision: CompletableFuture<Boolean>
)

data class Progress(
    val fileName: String,
    val index: Int,
    val count: Int,
    val doneBytes: Long,
    val totalBytes: Long,
    val bytesPerSec: Long
)

enum class Outcome { NONE, DONE, REJECTED, FAILED, VERIFY_FAILED, CANCELLED, BUSY }

object NearbyHolder {
    @Volatile
    private var instance: NearbyManager? = null

    fun get(context: Context): NearbyManager =
        instance ?: synchronized(this) {
            instance ?: NearbyManager(context.applicationContext).also { instance = it }
        }
}

class NearbyManager(context: Context) {

    private val appContext: Context = context.applicationContext
    private val nsd = appContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()
    @Volatile private var multicastLock: WifiManager.MulticastLock? = null

    // Android filters multicast packets unless an app holds this lock. NSD uses
    // mDNS multicast, so hold it only while advertising or searching for peers.
    private fun updateMulticastLock() {
        val shouldHold = receiving || searching
        synchronized(lock) {
            try {
                val current = multicastLock ?: wifiManager?.createMulticastLock("MyShare:nsd-discovery")?.also {
                    it.setReferenceCounted(false)
                    multicastLock = it
                } ?: return
                if (shouldHold && !current.isHeld) current.acquire()
                else if (!shouldHold && current.isHeld) current.release()
            } catch (_: Exception) {
                // Discovery still gets a chance to work on Android builds that
                // manage NSD multicast internally or restrict multicast locks.
            }
        }
    }
    // Bound concurrent inbound client handlers to avoid unbounded thread creation.
    private val clientSlots = Semaphore(MAX_CLIENT_HANDLERS)

    private val preferences = appContext.getSharedPreferences("myshare_preferences", Context.MODE_PRIVATE)
    var deviceName by mutableStateOf(
        clean(preferences.getString("device_name", null) ?: (Build.MODEL ?: "Android"))
    )
        private set

    fun updateDeviceName(rawName: String): Boolean {
        val next = clean(rawName).trim().take(32)
        if (next.isBlank()) return false
        deviceName = next
        preferences.edit().putString("device_name", next).apply()

        // Refresh the advertised NSD name without interrupting the listening socket.
        val port = server?.localPort
        val currentServer = server
        if (receiving && port != null && currentServer != null && !currentServer.isClosed) {
            registrationListener?.let { old ->
                try { nsd.unregisterService(old) } catch (_: Exception) {}
            }
            registrationListener = null
            registerService(port)
        }
        return true
    }

    var pairingCode by mutableStateOf(loadPairingCode())
        private set

    fun generatePairingCode(): String {
        val randomSecret = TransferCrypto.newSecret()
        val code = try {
            randomSecret.joinToString("") { "%02x".format(it) }
        } finally {
            randomSecret.fill(0)
        }
        if (!persistPairingCode(code)) {
            throw IllegalStateException("Could not protect the pairing secret with Android Keystore")
        }
        pairingCode = code
        return code
    }

    fun updatePairingCode(raw: String): Boolean {
        val normalized = raw.filterNot { it.isWhitespace() }.lowercase()
        if (normalized.length != 64 || normalized.any { it !in "0123456789abcdef" }) return false
        if (!persistPairingCode(normalized)) return false
        pairingCode = normalized
        return true
    }

    /**
     * Pairing material is encrypted with an AES-256 key held by Android Keystore.
     * Only the IV and ciphertext are stored in ordinary preferences.
     */
    private fun loadPairingCode(): String {
        val encrypted = preferences.getString("pairing_code_enc", null)
        val ivText = preferences.getString("pairing_code_iv", null)
        if (encrypted != null && ivText != null) {
            return try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    pairingStorageKey(),
                    GCMParameterSpec(128, Base64.decode(ivText, Base64.NO_WRAP))
                )
                val clear = cipher.doFinal(Base64.decode(encrypted, Base64.NO_WRAP))
                clear.toString(Charsets.UTF_8).also { clear.fill(0) }
            } catch (_: Exception) {
                ""
            }
        }

        val legacy = preferences.getString("pairing_code", null) ?: return ""
        val valid = legacy.takeIf {
            it.length == 64 && it.all { ch -> ch in "0123456789abcdef" }
        } ?: return ""
        return if (persistPairingCode(valid)) valid else ""
    }

    private fun persistPairingCode(code: String): Boolean = try {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, pairingStorageKey())
        val encrypted = cipher.doFinal(code.toByteArray(Charsets.UTF_8))
        preferences.edit()
            .putString("pairing_code_enc", Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putString("pairing_code_iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .remove("pairing_code")
            .commit()
    } catch (_: Exception) {
        false
    }

    private fun pairingStorageKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val alias = "myshare_pairing_storage_v1"
        val existing = store.getKey(alias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun pairingSecret(): ByteArray? {
        val code = pairingCode
        if (code.length != 64 || code.any { it !in "0123456789abcdef" }) return null
        return ByteArray(32) { i -> code.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }

    // Receiving state
    var receiving by mutableStateOf(false)
        private set
    var receiveReady by mutableStateOf(false)
        private set
    var receiveError by mutableStateOf<String?>(null)
        private set
    var receiveFailed by mutableStateOf(false)
        private set
    var incoming by mutableStateOf<String?>(null)
        private set
    var incomingRequest by mutableStateOf<IncomingRequest?>(null)
        private set
    var receiveProgress by mutableStateOf<Progress?>(null)
        private set
    var receiveOutcome by mutableStateOf(Outcome.NONE)
        private set
    var receiveSavedCount by mutableStateOf(0)
        private set

    // Searching and sending state
    val devices = mutableStateListOf<NearbyDevice>()
    var searching by mutableStateOf(false)
        private set
    var searchFailed by mutableStateOf(false)
        private set
    var connectedTo by mutableStateOf<String?>(null)
        private set
    var connectFailed by mutableStateOf(false)
        private set
    var transferring by mutableStateOf(false)
        private set
    var sendTargetName by mutableStateOf<String?>(null)
        private set
    var sendProgress by mutableStateOf<Progress?>(null)
        private set
    var sendOutcome by mutableStateOf(Outcome.NONE)
        private set
    var sendError by mutableStateOf<String?>(null)
        private set

    // Prevent delayed failures from an old receiver thread changing a newer session's UI.
    @Volatile private var receiveGeneration = 0L
    @Volatile
    private var server: ServerSocket? = null
    @Volatile
    private var registrationListener: NsdManager.RegistrationListener? = null
    @Volatile
    private var ownServiceName: String? = null

    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    // Invalidates callbacks from an earlier search after Stop or a restart.
    @Volatile private var discoveryGeneration = 0L

    @Volatile
    private var busy = false
    @Volatile
    private var cancelled = false
    @Volatile
    private var activeSocket: Socket? = null
    // Separate receiver socket lets Stop Receiving interrupt transfers even before
    // the first progress update (for example, while approval or resume setup is pending).
    @Volatile
    private var activeReceiveSocket: Socket? = null

    /**
     * Keep the CPU awake only while bytes are actively being transferred.
     * A timeout is a final safety net if Android kills the worker unexpectedly.
     */
    private fun acquireTransferWakeLock(tag: String): PowerManager.WakeLock {
        val power = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        return power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MyShare:$tag").apply {
            setReferenceCounted(false)
            acquire(6L * 60L * 60L * 1000L)
        }
    }

    // ---------- History ----------

    private fun record(
        direction: String,
        peer: String,
        names: List<String>,
        total: Long,
        outcome: Outcome,
        startedAt: Long
    ) {
        try {
            val now = System.currentTimeMillis()
            HistoryStore.add(
                appContext,
                HistoryEntry(
                    time = now,
                    direction = direction,
                    peer = peer,
                    firstName = names.firstOrNull() ?: "file",
                    count = names.size,
                    totalBytes = total,
                    status = outcome.name,
                    durationMs = if (startedAt > 0L) now - startedAt else 0L,
                    fileNames = names
                )
            )
        } catch (e: Exception) {
        }
    }

    // ---------- Receiving ----------

    fun startReceiving() {
        if (receiving) return
        val generation = ++receiveGeneration
        cancelled = false
        receiving = true
        updateMulticastLock()
        receiveReady = false
        receiveError = null
        receiveFailed = false
        incoming = null
        incomingRequest = null
        receiveOutcome = Outcome.NONE
        receiveProgress = null
        receiveSavedCount = 0
        thread(name = "myshare-server") {
            var mine: ServerSocket? = null
            try {
                val ss = ServerSocket(WifiDirectController.PORT)
                mine = ss
                if (!receiving) {
                    ss.close()
                    return@thread
                }
                server = ss
                registerService(ss.localPort)
                while (!ss.isClosed) {
                    val client = ss.accept()
                    if (!clientSlots.tryAcquire()) {
                        try {
                            client.close()
                        } catch (_: Exception) {
                        }
                        continue
                    }
                    thread(name = "myshare-client") {
                        try {
                            handleClient(client)
                        } finally {
                            clientSlots.release()
                        }
                    }
                }
            } catch (e: Exception) {
                if (receiving && receiveGeneration == generation) {
                    main.post {
                        // The receiver may have been stopped and restarted before this runs.
                        if (receiveGeneration == generation && receiving) {
                            receiving = false
                            updateMulticastLock()
                            receiveReady = false
                            receiveFailed = true
                            receiveError = e.message?.take(160) ?: "Could not start the receiving service"
                        }
                    }
                }
            } finally {
                try { mine?.close() } catch (_: Exception) {}
                if (server === mine) server = null
            }
        }
    }

    fun stopReceiving() {
        ++receiveGeneration
        synchronized(lock) {
            receiving = false
            cancelled = true
            try {
                activeReceiveSocket?.close()
            } catch (_: Exception) {
            }
        }
        receiveReady = false
        updateMulticastLock()
        receiveError = null
        incomingRequest?.decision?.complete(false)
        incomingRequest = null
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

    fun respond(accept: Boolean) {
        incomingRequest?.decision?.complete(accept)
    }

    fun cancelTransfer() {
        cancelled = true
        try {
            activeSocket?.close()
        } catch (e: Exception) {
        }
    }

    private fun registerService(port: Int) {
        val info = NsdServiceInfo()
        info.serviceName = deviceName
        info.serviceType = SERVICE_TYPE
        info.setPort(port)
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                // Ignore a late callback from a registration that has already been replaced.
                if (registrationListener !== this) return
                ownServiceName = serviceInfo.serviceName
                main.post {
                    if (registrationListener === this && receiving) {
                        receiveReady = true
                        receiveFailed = false
                        receiveError = null
                    }
                }
            }

            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                main.post {
                    // An old registration failure must not shut down a newer Receive session.
                    if (registrationListener !== this) return@post
                    registrationListener = null
                    ownServiceName = null
                    receiving = false
                    updateMulticastLock()
                    receiveReady = false
                    receiveFailed = true
                    receiveError = "Could not publish this phone on the local network (code $errorCode)"
                    // Stop the TCP listener too; otherwise its accept loop keeps the port
                    // occupied and a later Receive retry cannot bind to it.
                    try { server?.close() } catch (_: Exception) {}
                    server = null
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
                s.soTimeout = 10000
                val input = DataInputStream(s.getInputStream())
                val output = DataOutputStream(s.getOutputStream())
                when (input.readUTF()) {
                    HELLO -> {
                        val peer = clean(input.readUTF())
                        output.writeUTF(OK)
                        output.writeUTF(deviceName)
                        output.flush()
                        main.post { incoming = peer }
                    }
                    SEND -> {
                        // Register the accepted socket before the security handshake so
                        // Stop Receiving can close it even during pairing authentication.
                        val allowed = synchronized(lock) {
                            if (!receiving || cancelled) {
                                false
                            } else {
                                activeReceiveSocket = s
                                true
                            }
                        }
                        if (!allowed) return@use
                        try {
                            val secure = acceptSecureSession(input, output) ?: return@use
                            if (!receiving || cancelled) return@use
                            receiveFiles(s, secure.first, secure.second)
                        } finally {
                            if (activeReceiveSocket === s) activeReceiveSocket = null
                        }
                    }
                    else -> {}
                }
            }
        } catch (e: Exception) {
            main.post {
                if (receiving) {
                    receiveError = e.message?.take(180) ?: "Incoming connection ended unexpectedly. Check both phones and try again."
                }
            }
        }
    }

    private fun acceptSecureSession(rawInput: DataInputStream, rawOutput: DataOutputStream): Pair<DataInputStream, DataOutputStream>? {
        val secret = pairingSecret() ?: run {
            main.post { receiveError = "Transfer blocked: secure pairing is not configured on this phone." }
            rawOutput.writeBoolean(false)
            rawOutput.flush()
            return null
        }
        if (rawInput.readUTF() != SECURE_MAGIC) {
            main.post { receiveError = "Transfer blocked: the sender is using an incompatible transfer protocol." }
            rawOutput.writeBoolean(false)
            rawOutput.flush()
            secret.fill(0)
            return null
        }
        val salt = ByteArray(32)
        rawInput.readFully(salt)
        val suppliedProof = ByteArray(32)
        rawInput.readFully(suppliedProof)
        val expected = TransferCrypto.pairingProof(secret, salt + "sender".toByteArray())
        if (!TransferCrypto.constantTimeEquals(suppliedProof, expected)) {
            main.post { receiveError = "Transfer blocked: the pairing codes on the two phones do not match." }
            rawOutput.writeBoolean(false)
            rawOutput.flush()
            secret.fill(0)
            return null
        }
        rawOutput.writeBoolean(true)
        rawOutput.write(TransferCrypto.pairingProof(secret, salt + "receiver".toByteArray()))
        rawOutput.flush()
        val keys = TransferCrypto.deriveSessionKeys(secret, salt, SECURE_MAGIC.toByteArray(), false)
        secret.fill(0)
        main.post { receiveError = null }
        return Pair(
            DataInputStream(TransferCrypto.secureInput(rawInput, keys.receiveKey, keys.receiveNoncePrefix)),
            DataOutputStream(TransferCrypto.secureOutput(rawOutput, keys.sendKey, keys.sendNoncePrefix))
        )
    }

    private fun beginSecureSession(rawInput: DataInputStream, rawOutput: DataOutputStream): Pair<DataInputStream, DataOutputStream> {
        val secret = pairingSecret() ?: throw IOException("Set the same 64-character pairing code on both phones first")
        val salt = TransferCrypto.newSessionSalt()
        rawOutput.writeUTF(SECURE_MAGIC); rawOutput.write(salt)
        rawOutput.write(TransferCrypto.pairingProof(secret, salt + "sender".toByteArray())); rawOutput.flush()
        if (!rawInput.readBoolean()) throw IOException("Pairing failed: receiver does not have the same code")
        val receiverProof = ByteArray(32); rawInput.readFully(receiverProof)
        val expected = TransferCrypto.pairingProof(secret, salt + "receiver".toByteArray())
        if (!TransferCrypto.constantTimeEquals(receiverProof, expected)) { secret.fill(0); throw IOException("Receiver authentication failed") }
        val keys = TransferCrypto.deriveSessionKeys(secret, salt, SECURE_MAGIC.toByteArray(), true)
        secret.fill(0)
        return Pair(DataInputStream(TransferCrypto.secureInput(rawInput, keys.receiveKey, keys.receiveNoncePrefix)), DataOutputStream(TransferCrypto.secureOutput(rawOutput, keys.sendKey, keys.sendNoncePrefix)))
    }

    private fun receiveFiles(s: Socket, input: DataInputStream, output: DataOutputStream) {
        val transferId = input.readUTF()
        if (!transferId.matches(Regex("[a-f0-9]{64}"))) {
            output.writeInt(0)
            output.flush()
            return
        }
        val sender = clean(input.readUTF())
        val count = input.readInt()
        if (count < 1 || count > MAX_FILES) {
            output.writeInt(0)
            output.flush()
            return
        }
        val names = ArrayList<String>()
        val sizes = ArrayList<Long>()
        var declaredTotal = 0L
        for (i in 0 until count) {
            names.add(safeName(input.readUTF()))
            val size = input.readLong()
            if (size < 0L || size > MAX_FILE_BYTES || declaredTotal > MAX_TOTAL_BYTES - size) {
                // Reply immediately instead of leaving the sender waiting for its request timeout.
                output.writeInt(0)
                output.flush()
                return
            }
            declaredTotal += size
            sizes.add(size)
        }

        val gotIt = synchronized(lock) {
            if (busy) {
                false
            } else {
                // A previous user-cancelled transfer must not poison the next receive session.
                // Stop Receiving is still guarded by the receiving flag and socket closure.
                cancelled = false
                busy = true
                true
            }
        }
        if (!gotIt) {
            output.writeInt(2)
            output.flush()
            return
        }

        activeSocket = s
        activeReceiveSocket = s
        var transferWakeLock: PowerManager.WakeLock? = null
        try {
            val decision = CompletableFuture<Boolean>()
            val request = IncomingRequest(sender, names, sizes, decision)
            main.post {
                receiveOutcome = Outcome.NONE
                receiveError = null
                receiveProgress = null
                incomingRequest = request
            }
            val accepted = try {
                decision.get(REQUEST_WAIT_SECONDS, TimeUnit.SECONDS)
            } catch (e: Exception) {
                false
            }
            main.post { incomingRequest = null }
            output.writeInt(if (accepted) 1 else 0)
            output.flush()
            if (!accepted) {
                main.post { receiveOutcome = Outcome.REJECTED }
                record("received", sender, names, sizes.sum(), Outcome.REJECTED, 0L)
                return
            }

            transferWakeLock = acquireTransferWakeLock("receive")
            s.soTimeout = IO_TIMEOUT_MS
            val total = sizes.sum()
            val resumeStore = TransferResumeStore(appContext)
            val partialFiles = names.indices.map { i ->
                resumeStore.partial(transferId, i, names[i], sizes[i])
            }
            val resumeOffsets = LongArray(count) { i ->
                resumeStore.validOffset(partialFiles[i], sizes[i])
            }
            resumeOffsets.forEach(output::writeLong)
            output.flush()
            var done = resumeOffsets.sum()
            var saved = 0
            var lastUi = 0L
            val start = System.currentTimeMillis()
            val buf = ByteArray(BUFFER)
            try {
                for (i in 0 until count) {
                    val part = partialFiles[i]
                    val alreadySaved = resumeStore.isCompleted(part, sizes[i])
                    val digest = resumeStore.digestExisting(part)
                    var verified = false
                    var savedOk = false
                    resumeStore.append(part).use { partOut ->
                        try {
                            var remaining = sizes[i] - resumeOffsets[i]
                            while (remaining > 0L) {
                                val want = minOf(buf.size.toLong(), remaining).toInt()
                                val n = input.read(buf, 0, want)
                                if (n < 0) throw EOFException()
                                partOut.write(buf, 0, n)
                                digest.update(buf, 0, n)
                                remaining -= n
                                done += n
                                val now = System.currentTimeMillis()
                                if (now - lastUi >= 200) {
                                    lastUi = now
                                    val p = makeProgress(names[i], i, count, done, total, start)
                                    main.post { receiveProgress = p }
                                }
                            }
                        } finally {
                            // Persist every received byte even when the socket drops mid-file.
                            // This makes the next retry's resume offset reflect durable data.
                            partOut.fd.sync()
                        }
                    }
                    val theirs = ByteArray(32)
                    input.readFully(theirs)
                    verified = MessageDigest.isEqual(theirs, digest.digest()) && part.length() == sizes[i]
                    if (!verified) resumeStore.remove(part)
                    var saveFailure: Exception? = null
                    if (verified && alreadySaved) {
                        // This file was committed during an earlier attempt of this batch.
                        // Verify it again, acknowledge it, and do not create a duplicate.
                        savedOk = true
                    } else if (verified) {
                        var sink: Sink? = null
                        try {
                            sink = openSink(names[i])
                            resumeStore.copyTo(part, sink.stream)
                            sink.finish(true)
                            // Keep the verified bytes plus this marker until the whole
                            // batch succeeds, so retries can skip already-saved files.
                            resumeStore.markCompleted(part)
                            savedOk = true
                        } catch (e: Exception) {
                            saveFailure = e
                            try { sink?.finish(false) } catch (_: Exception) {}
                        }
                    }
                    // ACK codes distinguish integrity failure from a verified file that
                    // could not be committed to device storage.
                    output.writeInt(
                        when {
                            savedOk -> ACK_SAVED
                            verified -> ACK_SAVE_FAILED
                            else -> ACK_VERIFY_FAILED
                        }
                    )
                    output.flush()
                    if (!savedOk) {
                        val result = if (verified) Outcome.FAILED else Outcome.VERIFY_FAILED
                        val detail = saveFailure?.message?.take(120)
                        main.post {
                            receiveProgress = null
                            receiveOutcome = result
                            receiveError = if (verified) {
                                "Could not save ${names[i]} to Downloads/MyShare. ${detail ?: "Check available storage and try again."}"
                            } else {
                                "File verification failed for ${names[i]}. The incomplete copy was discarded."
                            }
                        }
                        record("received", sender, names, total, result, start)
                        return
                    }
                    saved++
                    // Keep completed staging data until every file in this batch is saved.
                    // A later interruption can then resume without creating duplicates.
                    // Keep the visible count accurate if a later file in this batch fails.
                    main.post { receiveSavedCount = saved }
                }
                partialFiles.forEach(resumeStore::remove)
                main.post {
                    receiveProgress = null
                    receiveSavedCount = saved
                    receiveOutcome = Outcome.DONE
                }
                record("received", sender, names, total, Outcome.DONE, start)
            } catch (e: Exception) {
                val result = if (cancelled) Outcome.CANCELLED else Outcome.FAILED
                main.post {
                    receiveProgress = null
                    receiveOutcome = result
                    receiveError = e.message?.take(180) ?: if (cancelled) {
                        "Transfer cancelled."
                    } else {
                        "Connection interrupted while receiving. Try sending again."
                    }
                }
                record("received", sender, names, total, result, start)
            }
        } finally {
            try {
                if (transferWakeLock?.isHeld == true) transferWakeLock?.release()
            } catch (_: Exception) {
            }
            busy = false
            activeSocket = null
            if (activeReceiveSocket === s) activeReceiveSocket = null
        }
    }

    private class Sink(val stream: OutputStream, val finish: (Boolean) -> Unit)

    private fun openSink(name: String): Sink {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = appContext.contentResolver
            val uniqueName = uniqueMediaStoreName(name)
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, uniqueName)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MyShare")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Could not create file")
            val out = resolver.openOutputStream(uri)
            if (out == null) {
                resolver.delete(uri, null, null)
                throw IOException("Could not open destination file")
            }
            return Sink(out) { ok ->
                try {
                    out.close()
                } catch (e: Exception) {
                    resolver.delete(uri, null, null)
                    throw IOException("Could not close destination file", e)
                }
                if (ok) {
                    val finished = ContentValues().apply {
                        put(MediaStore.MediaColumns.IS_PENDING, 0)
                    }
                    val updated = resolver.update(uri, finished, null, null)
                    if (updated <= 0) {
                        resolver.delete(uri, null, null)
                        throw IOException("Could not finalize destination file")
                    }
                } else {
                    resolver.delete(uri, null, null)
                }
            }
        }

        val downloads = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: throw IOException("App-specific Downloads storage is unavailable")
        val dir = File(downloads, "MyShare")
        if (!dir.exists() && !dir.mkdirs()) {
            throw IOException("Could not create the MyShare Downloads folder")
        }
        if (!dir.isDirectory || !dir.canWrite()) {
            throw IOException("MyShare Downloads folder is not writable")
        }
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var target = File(dir, name)
        var n = 1
        while (target.exists()) {
            target = File(dir, "$base ($n)$ext")
            n++
        }
        val part = File(dir, target.name + ".part")
        val out = FileOutputStream(part)
        return Sink(out) { ok ->
            try {
                out.close()
            } catch (e: Exception) {
                part.delete()
                throw IOException("Could not close destination file", e)
            }
            if (ok) {
                if (!part.renameTo(target)) {
                    part.delete()
                    throw IOException("Could not finalize destination file")
                }
            } else {
                part.delete()
            }
        }
    }

    /**
     * Avoid overwriting or creating confusing duplicate names in Downloads/MyShare.
     * MediaStore permits multiple rows with the same display name, so choose an
     * unused name before inserting the destination row.
     */
    private fun uniqueMediaStoreName(original: String): String {
        val safe = safeName(original)
        val dot = safe.lastIndexOf('.')
        val base = if (dot > 0) safe.substring(0, dot) else safe
        val extension = if (dot > 0) safe.substring(dot) else ""
        val relativePath = Environment.DIRECTORY_DOWNLOADS + "/MyShare"
        val resolver = appContext.contentResolver

        fun exists(candidate: String): Boolean {
            val cursor = resolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.DISPLAY_NAME}=?",
                arrayOf(relativePath, candidate),
                null
            )
            return cursor?.use { it.moveToFirst() } ?: false
        }

        if (!exists(safe)) return safe
        var index = 1
        while (index < Int.MAX_VALUE) {
            val candidate = "$base ($index)$extension"
            if (!exists(candidate)) return candidate
            index++
        }
        throw IOException("Could not create a unique destination filename")
    }

    // ---------- Searching ----------

    fun startSearching() {
        if (searching) return
        val generation = synchronized(resolveQueue) {
            discoveryGeneration += 1L
            resolveQueue.clear()
            resolving = false
            discoveryGeneration
        }
        devices.clear()
        searchFailed = false
        connectedTo = null
        connectFailed = false

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {
                // A callback from a stopped search must never revive its state.
                if (generation != discoveryGeneration || discoveryListener !== this) return
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (!isCurrentDiscovery(generation, this)) return
                if (serviceInfo.serviceName == ownServiceName) return
                synchronized(resolveQueue) {
                    if (generation != discoveryGeneration || discoveryListener !== this) return
                    // NSD may report the same service more than once.
                    if (resolveQueue.none { it.serviceName == serviceInfo.serviceName }) {
                        resolveQueue.addLast(serviceInfo)
                    }
                }
                resolveNext(generation, this)
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                if (!isCurrentDiscovery(generation, this)) return
                val lostName = serviceInfo.serviceName
                main.post {
                    if (isCurrentDiscovery(generation, this)) {
                        devices.removeAll { it.name == lostName }
                    }
                }
            }

            override fun onDiscoveryStopped(serviceType: String) {
                // stopSearching() owns the state transition; this callback can arrive late.
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                main.post {
                    if (generation == discoveryGeneration && discoveryListener === this) {
                        searching = false
                        updateMulticastLock()
                        searchFailed = true
                        discoveryListener = null
                        devices.clear()
                        synchronized(resolveQueue) {
                            resolveQueue.clear()
                            resolving = false
                        }
                    }
                }
                try { nsd.stopServiceDiscovery(this) } catch (_: Exception) {}
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                main.post {
                    if (generation == discoveryGeneration && discoveryListener === this && !searching) {
                        searchFailed = true
                    }
                }
            }
        }
        discoveryListener = listener
        searching = true
        updateMulticastLock()
        try {
            nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: Exception) {
            if (generation == discoveryGeneration && discoveryListener === listener) {
                discoveryListener = null
                searching = false
                updateMulticastLock()
                searchFailed = true
                devices.clear()
                synchronized(resolveQueue) {
                    resolveQueue.clear()
                    resolving = false
                }
            }
            try { nsd.stopServiceDiscovery(listener) } catch (_: Exception) {}
        }
    }

    fun stopSearching() {
        searching = false
        updateMulticastLock()
        val listener = discoveryListener
        discoveryListener = null
        synchronized(resolveQueue) {
            discoveryGeneration += 1L
            resolveQueue.clear()
            resolving = false
        }
        if (listener != null) {
            try {
                nsd.stopServiceDiscovery(listener)
            } catch (_: Exception) {
                // Discovery may already have stopped or failed.
            }
        }
    }

    private fun isCurrentDiscovery(
        generation: Long,
        listener: NsdManager.DiscoveryListener
    ): Boolean = searching && generation == discoveryGeneration && discoveryListener === listener

    @Suppress("DEPRECATION")
    private fun resolveNext(
        generation: Long,
        listener: NsdManager.DiscoveryListener
    ) {
        val next = synchronized(resolveQueue) {
            if (generation != discoveryGeneration || discoveryListener !== listener ||
                !searching || resolving || resolveQueue.isEmpty()
            ) {
                null
            } else {
                resolving = true
                resolveQueue.removeFirst()
            }
        } ?: return

        try {
            nsd.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    finishResolve(generation, listener)
                }

                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    val address = serviceInfo.host
                    if (address != null && serviceInfo.serviceName != ownServiceName &&
                        isCurrentDiscovery(generation, listener)
                    ) {
                        val device = NearbyDevice(serviceInfo.serviceName, address, serviceInfo.port)
                        main.post {
                            if (isCurrentDiscovery(generation, listener)) {
                                devices.removeAll { it.name == device.name }
                                devices.add(device)
                            }
                        }
                    }
                    finishResolve(generation, listener)
                }
            })
        } catch (_: Exception) {
            finishResolve(generation, listener)
        }
    }

    private fun finishResolve(
        generation: Long,
        listener: NsdManager.DiscoveryListener
    ) {
        val shouldContinue = synchronized(resolveQueue) {
            if (generation != discoveryGeneration || discoveryListener !== listener || !searching) {
                false
            } else {
                resolving = false
                true
            }
        }
        if (shouldContinue) resolveNext(generation, listener)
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
                    val output = DataOutputStream(s.getOutputStream().buffered())
                    val input = DataInputStream(s.getInputStream().buffered())
                    output.writeUTF(HELLO)
                    output.writeUTF(deviceName)
                    output.flush()
                    if (input.readUTF() == OK) {
                        val peer = clean(input.readUTF())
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

    // ---------- Sending ----------

    fun sendFiles(device: NearbyDevice, items: List<SendItem>) {
        if (items.isEmpty()) return
        if (items.size > MAX_FILES) {
            sendOutcome = Outcome.FAILED
            return
        }
        val gotIt = synchronized(lock) {
            if (busy) {
                false
            } else {
                busy = true
                true
            }
        }
        if (!gotIt) {
            sendOutcome = Outcome.BUSY
            return
        }
        cancelled = false
        sendOutcome = Outcome.NONE
        sendError = null
        sendProgress = null
        sendTargetName = device.name
        transferring = true

        thread(name = "myshare-send") {
            val startedAt = System.currentTimeMillis()
            var outcome = Outcome.FAILED
            var recordedSizes = items.map { it.size }
            var transferWakeLock: PowerManager.WakeLock? = null
            try {
                transferWakeLock = acquireTransferWakeLock("send")
                Socket().use outer@{ s ->
                    activeSocket = s
                    // A cancel tap can arrive after the worker is launched but before
                    // this socket exists. Check the flag so that early cancellation wins.
                    if (cancelled) throw IOException("Transfer cancelled.")
                    s.connect(InetSocketAddress(device.address, device.port), 5000)
                    if (cancelled) throw IOException("Transfer cancelled.")
                    s.soTimeout = (REQUEST_WAIT_SECONDS * 1000L + 15000L).toInt()
                    val rawOutput = DataOutputStream(s.getOutputStream())
                    val rawInput = DataInputStream(s.getInputStream())
                    rawOutput.writeUTF(SEND)
                    rawOutput.flush()
                    val secure = beginSecureSession(rawInput, rawOutput)
                    val output = secure.second
                    val input = secure.first
                    val resolver = appContext.contentResolver
                    val transferId = stableTransferId(items)
                    output.writeUTF(transferId)

                    val sizes = items.map { item ->
                        val len = try {
                            resolver.openAssetFileDescriptor(item.uri, "r")?.use { it.length } ?: -1L
                        } catch (e: Exception) {
                            -1L
                        }
                        if (len >= 0L) len else item.size
                    }
                    // Record the same sizes advertised to the receiver, not possibly stale picker metadata.
                    recordedSizes = sizes
                    var totalSize = 0L
                    for (size in sizes) {
                        if (size < 0L || size > MAX_FILE_BYTES) {
                            throw IOException("File size is unavailable or exceeds the transfer limit")
                        }
                        if (totalSize > MAX_TOTAL_BYTES - size) {
                            throw IOException("The selected files exceed the transfer limit")
                        }
                        totalSize += size
                    }

                    output.writeUTF(deviceName)
                    output.writeInt(items.size)
                    for (i in items.indices) {
                        output.writeUTF(safeName(items[i].name).take(100))
                        output.writeLong(sizes[i])
                    }
                    output.flush()

                    val reply = input.readInt()
                    if (reply != 1) {
                        outcome = if (reply == 2) Outcome.BUSY else Outcome.REJECTED
                        return@outer
                    }
                    val resumeOffsets = LongArray(items.size) { input.readLong() }
                    if (resumeOffsets.indices.any { resumeOffsets[it] < 0L || resumeOffsets[it] > sizes[it] }) {
                        throw IOException("Receiver returned an invalid resume position")
                    }

                    s.soTimeout = IO_TIMEOUT_MS
                    val total = sizes.sum()
                    var done = 0L
                    var lastUi = 0L
                    val start = System.currentTimeMillis()
                    val buf = ByteArray(BUFFER)

                    for (i in items.indices) {
                        val digest = MessageDigest.getInstance("SHA-256")
                        val stream = resolver.openInputStream(items[i].uri)
                            ?: throw IOException("Could not open file")
                        stream.use { src ->
                            var prefixRemaining = resumeOffsets[i]
                            while (prefixRemaining > 0L) {
                                val want = minOf(buf.size.toLong(), prefixRemaining).toInt()
                                val n = src.read(buf, 0, want)
                                if (n < 0) throw EOFException("Source changed before resume position")
                                digest.update(buf, 0, n)
                                prefixRemaining -= n
                            }
                            done += resumeOffsets[i]
                            var remaining = sizes[i] - resumeOffsets[i]
                            while (remaining > 0) {
                                val want = minOf(buf.size.toLong(), remaining).toInt()
                                val n = src.read(buf, 0, want)
                                if (n < 0) throw EOFException()
                                output.write(buf, 0, n)
                                digest.update(buf, 0, n)
                                remaining -= n
                                done += n
                                val now = System.currentTimeMillis()
                                if (now - lastUi >= 200) {
                                    lastUi = now
                                    val p = makeProgress(items[i].name, i, items.size, done, total, start)
                                    main.post { sendProgress = p }
                                }
                            }
                            if (src.read() != -1) {
                                throw IOException("The selected file changed while it was being sent")
                            }
                        }
                        output.write(digest.digest())
                        output.flush()
                        when (input.readInt()) {
                            ACK_SAVED -> Unit
                            ACK_VERIFY_FAILED -> {
                                outcome = Outcome.VERIFY_FAILED
                                return@outer
                            }
                            ACK_SAVE_FAILED -> {
                                outcome = Outcome.FAILED
                                return@outer
                            }
                            else -> throw IOException("Receiver returned an unknown file acknowledgement")
                        }
                    }
                    outcome = Outcome.DONE
                }
            } catch (e: Exception) {
                outcome = if (cancelled) Outcome.CANCELLED else Outcome.FAILED
                val detail = e.message?.take(180)?.ifBlank { null }
                main.post {
                    sendError = if (cancelled) "Transfer cancelled." else detail ?: "Connection failed. Check both phones are on the same local Wi-Fi or hotspot and have scanned the same pairing QR."
                }
            } finally {
                try {
                    if (transferWakeLock?.isHeld == true) transferWakeLock?.release()
                } catch (_: Exception) {
                }
                activeSocket = null
                busy = false
                val result = outcome
                record(
                    "sent",
                    device.name,
                    items.map { it.name },
                    recordedSizes.sum(),
                    result,
                    startedAt
                )
                main.post {
                    sendOutcome = result
                    sendProgress = null
                    transferring = false
                }
            }
        }
    }

    // ---------- Helpers ----------

    private fun stableTransferId(items: List<SendItem>): String {
        val identity = items.joinToString("\n") { "${it.uri}| ${it.name}| ${it.size}" }
        return MessageDigest.getInstance("SHA-256").digest(identity.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    private fun makeProgress(
        name: String,
        index: Int,
        count: Int,
        done: Long,
        total: Long,
        start: Long
    ): Progress {
        val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        return Progress(name, index, count, done, total, done * 1000L / elapsed)
    }

    private fun safeName(raw: String): String {
        val last = raw.substringAfterLast('/').substringAfterLast('\\')
        val cleaned = last
            .filter { !it.isISOControl() && it !in ":*?\"<>|" }
            .trim()
            .trimStart('.')
            .take(128)
        return if (cleaned.isEmpty()) "file" else cleaned
    }

    private fun clean(text: String): String =
        text.filter { !it.isISOControl() }.take(64)

    companion object {
        const val SERVICE_TYPE = "_myshare._tcp."
        const val HELLO = "MYSHARE_HELLO"
        const val OK = "MYSHARE_OK"
        const val SEND = "MYSHARE_SEND"
        const val SECURE_MAGIC = "MYSHARE_SECURE_V1"
        const val MAX_FILES = 500
        const val MAX_CLIENT_HANDLERS = 4
        const val MAX_FILE_BYTES = 20L * 1024L * 1024L * 1024L
        const val MAX_TOTAL_BYTES = 50L * 1024L * 1024L * 1024L
        const val BUFFER = 64 * 1024
        const val IO_TIMEOUT_MS = 30000
        const val REQUEST_WAIT_SECONDS = 60L
        private const val ACK_SAVED = 1
        private const val ACK_VERIFY_FAILED = 0
        private const val ACK_SAVE_FAILED = 2
    }
}