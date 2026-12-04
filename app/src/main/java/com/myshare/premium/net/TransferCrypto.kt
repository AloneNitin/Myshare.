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
            return if (initiator) {
                SessionKeys(firstKey, secondKey, firstPrefix, secondPrefix)
            } else {
                SessionKeys(secondKey, firstKey, secondPrefix, firstPrefix)
            }
        } finally {
            prk.fill(0)
        }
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
