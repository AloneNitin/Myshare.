package com.myshare.premium.net

import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import java.security.SecureRandom

/**
 * Cryptographic building blocks for the versioned MyShare encrypted-transfer protocol.
 * A fresh session key and nonce prefix must be created for every connection.
 */
internal object TransferCrypto {
    private const val KEY_BYTES = 32
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128
    private const val HKDF_HASH_BYTES = 32
    private val random = SecureRandom()

    data class SessionKeys(
        val sendKey: ByteArray,
        val receiveKey: ByteArray,
        val sendNoncePrefix: ByteArray,
        val receiveNoncePrefix: ByteArray
    )

    fun newSecret(): ByteArray = ByteArray(KEY_BYTES).also(random::nextBytes)

    fun newNoncePrefix(): ByteArray = ByteArray(4).also(random::nextBytes)

    /**
     * Derive independent directional keys from a high-entropy paired secret.
     * The caller supplies a fresh 32-byte session salt and a transcript-bound context.
     */
    fun deriveSessionKeys(
        pairedSecret: ByteArray,
        sessionSalt: ByteArray,
        context: ByteArray,
        initiator: Boolean
    ): SessionKeys {
        require(pairedSecret.size >= KEY_BYTES) { "Pairing secret must contain at least 256 bits" }
        require(sessionSalt.size >= 16) { "Session salt must contain at least 128 bits" }
        val prk = hmac(sessionSalt, pairedSecret)
        try {
            val material = hkdfExpand(prk, "MyShare/v1/".toByteArray(Charsets.UTF_8) + context, 72)
            val firstKey = material.copyOfRange(0, 32)
            val secondKey = material.copyOfRange(32, 64)
            val firstPrefix = material.copyOfRange(64, 68)
            val secondPrefix = material.copyOfRange(68, 72)
            material.fill(0)
            return if (initiator) {
                SessionKeys(firstKey, secondKey, firstPrefix, secondPrefix)
            } else {
                SessionKeys(secondKey, firstKey, secondPrefix, firstPrefix)
            }
        } finally {
            prk.fill(0)
        }
    }


    fun newSessionSalt(): ByteArray = ByteArray(32).also(random::nextBytes)

    fun pairingProof(secret: ByteArray, data: ByteArray): ByteArray = hmac(secret, data)

    fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean =
        java.security.MessageDigest.isEqual(a, b)

    fun secureInput(raw: java.io.InputStream, key: ByteArray, prefix: ByteArray): java.io.InputStream =
        SecureRecordInputStream(raw, key, prefix)

    fun secureOutput(raw: java.io.OutputStream, key: ByteArray, prefix: ByteArray): java.io.OutputStream =
        SecureRecordOutputStream(raw, key, prefix)

    private class SecureRecordOutputStream(
        private val raw: java.io.OutputStream,
        private val key: ByteArray,
        private val prefix: ByteArray
    ) : java.io.OutputStream() {
        private var sequence = 0L
        override fun write(value: Int) = write(byteArrayOf(value.toByte()), 0, 1)
        override fun write(buffer: ByteArray, offset: Int, length: Int) {
            if (length == 0) return
            require(length <= 128 * 1024) { "Encrypted record too large" }
            check(sequence >= 0L) { "Encryption sequence exhausted" }
            val aad = ByteBuffer.allocate(8).putLong(sequence).array()
            val encrypted = encrypt(key, prefix, sequence, aad, buffer.copyOfRange(offset, offset + length))
            raw.write(ByteBuffer.allocate(4).putInt(encrypted.size).array())
            raw.write(encrypted)
            sequence++
        }
        override fun flush() = raw.flush()
        override fun close() = raw.flush()
    }

    private class SecureRecordInputStream(
        private val raw: java.io.InputStream,
        private val key: ByteArray,
        private val prefix: ByteArray
    ) : java.io.InputStream() {
        private var sequence = 0L
        private var current = ByteArray(0)
        private var offset = 0
        override fun read(): Int {
            val one = ByteArray(1)
            val n = read(one, 0, 1)
            return if (n < 0) -1 else one[0].toInt() and 0xff
        }
        override fun read(buffer: ByteArray, start: Int, length: Int): Int {
            if (length == 0) return 0
            if (offset >= current.size && !loadRecord()) return -1
            val amount = minOf(length, current.size - offset)
            current.copyInto(buffer, start, offset, offset + amount)
            offset += amount
            return amount
        }
        private fun loadRecord(): Boolean {
            val first = raw.read()
            if (first < 0) return false
            val header = ByteArray(4)
            header[0] = first.toByte()
            var readCount = 1
            while (readCount < 4) {
                val n = raw.read(header, readCount, 4 - readCount)
                if (n < 0) throw java.io.EOFException("Truncated encrypted record header")
                readCount += n
            }
            val size = ByteBuffer.wrap(header).int
            require(size in 16..(128 * 1024 + 16)) { "Invalid encrypted record size" }
            val encrypted = ByteArray(size)
            readCount = 0
            while (readCount < size) {
                val n = raw.read(encrypted, readCount, size - readCount)
                if (n < 0) throw java.io.EOFException("Truncated encrypted record")
                readCount += n
            }
            val aad = ByteBuffer.allocate(8).putLong(sequence).array()
            current = decrypt(key, prefix, sequence, aad, encrypted)
            offset = 0
            sequence++
            return true
        }
        override fun close() = raw.close()
    }

    fun encrypt(
        key: ByteArray,
        noncePrefix: ByteArray,
        sequence: Long,
        associatedData: ByteArray,
        plaintext: ByteArray
    ): ByteArray = crypt(Cipher.ENCRYPT_MODE, key, noncePrefix, sequence, associatedData, plaintext)

    fun decrypt(
        key: ByteArray,
        noncePrefix: ByteArray,
        sequence: Long,
        associatedData: ByteArray,
        ciphertext: ByteArray
    ): ByteArray = crypt(Cipher.DECRYPT_MODE, key, noncePrefix, sequence, associatedData, ciphertext)

    fun nonce(prefix: ByteArray, sequence: Long): ByteArray {
        require(prefix.size == 4) { "Nonce prefix must be 4 bytes" }
        require(sequence >= 0L) { "Nonce sequence exhausted" }
        return ByteBuffer.allocate(NONCE_BYTES).order(ByteOrder.BIG_ENDIAN)
            .put(prefix)
            .putLong(sequence)
            .array()
    }

    private fun crypt(
        mode: Int,
        key: ByteArray,
        prefix: ByteArray,
        sequence: Long,
        aad: ByteArray,
        input: ByteArray
    ): ByteArray {
        require(key.size == KEY_BYTES) { "AES-256 key required" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce(prefix, sequence)))
        cipher.updateAAD(aad)
        return cipher.doFinal(input)
    }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    private fun hkdfExpand(prk: ByteArray, info: ByteArray, length: Int): ByteArray {
        require(length in 1..(255 * HKDF_HASH_BYTES))
        val output = ByteArray(length)
        var previous = ByteArray(0)
        var offset = 0
        var counter = 1
        while (offset < length) {
            previous = hmac(prk, previous + info + byteArrayOf(counter.toByte()))
            val amount = minOf(previous.size, length - offset)
            previous.copyInto(output, offset, 0, amount)
            offset += amount
            counter++
        }
        previous.fill(0)
        return output
    }
}
