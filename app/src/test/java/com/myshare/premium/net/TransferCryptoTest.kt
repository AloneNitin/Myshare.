package com.myshare.premium.net

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class TransferCryptoTest {
    @Test
    fun senderAndReceiverDeriveMatchingDirectionalKeys() {
        val secret = ByteArray(32) { (it + 1).toByte() }
        val salt = ByteArray(32) { (it + 11).toByte() }
        val context = "MyShare test session".toByteArray()
        val sender = TransferCrypto.deriveSessionKeys(secret, salt, context, true)
        val receiver = TransferCrypto.deriveSessionKeys(secret, salt, context, false)

        assertArrayEquals(sender.sendKey, receiver.receiveKey)
        assertArrayEquals(sender.receiveKey, receiver.sendKey)
        assertArrayEquals(sender.sendNoncePrefix, receiver.receiveNoncePrefix)
        assertArrayEquals(sender.receiveNoncePrefix, receiver.sendNoncePrefix)
    }

    @Test
    fun encryptedStreamRoundTripsLargePayload() {
        val secret = ByteArray(32) { (it * 3).toByte() }
        val salt = ByteArray(32) { (it * 7).toByte() }
        val keys = TransferCrypto.deriveSessionKeys(secret, salt, byteArrayOf(1, 2, 3), true)
        val payload = ByteArray(300_000) { (it % 251).toByte() }
        val encrypted = ByteArrayOutputStream()
        TransferCrypto.secureOutput(encrypted, keys.sendKey, keys.sendNoncePrefix).use { out ->
            var offset = 0
            while (offset < payload.size) {
                val amount = minOf(64 * 1024, payload.size - offset)
                out.write(payload, offset, amount)
                offset += amount
            }
            out.flush()
        }

        val received = ByteArrayOutputStream()
        TransferCrypto.secureInput(
            ByteArrayInputStream(encrypted.toByteArray()),
            keys.sendKey,
            keys.sendNoncePrefix
        ).use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                received.write(buffer, 0, count)
            }
        }
        assertArrayEquals(payload, received.toByteArray())
    }

    @Test
    fun modifiedCiphertextIsRejected() {
        val key = ByteArray(32) { it.toByte() }
        val prefix = byteArrayOf(1, 2, 3, 4)
        val encrypted = TransferCrypto.encrypt(key, prefix, 0L, byteArrayOf(9), "hello".toByteArray())
        encrypted[0] = (encrypted[0].toInt() xor 1).toByte()

        assertThrows(javax.crypto.AEADBadTagException::class.java) {
            TransferCrypto.decrypt(key, prefix, 0L, byteArrayOf(9), encrypted)
        }
    }

    @Test
    fun keyDerivationRejectsShortPairingSecret() {
        assertThrows(IllegalArgumentException::class.java) {
            TransferCrypto.deriveSessionKeys(ByteArray(31), ByteArray(32), byteArrayOf(1), true)
        }
    }

    @Test
    fun pairingProofRejectsDifferentSecretsAndContexts() {
        val secret = ByteArray(32) { (it + 2).toByte() }
        val wrongSecret = ByteArray(32) { (it + 3).toByte() }
        val transcript = "session-salt|sender".toByteArray()
        val proof = TransferCrypto.pairingProof(secret, transcript)

        assertNotEquals(
            proof.toList(),
            TransferCrypto.pairingProof(wrongSecret, transcript).toList()
        )
        assertNotEquals(
            proof.toList(),
            TransferCrypto.pairingProof(secret, "session-salt|receiver".toByteArray()).toList()
        )
        assertArrayEquals(proof, TransferCrypto.pairingProof(secret, transcript))
    }

    @Test
    fun keyDerivationRejectsShortSessionSalt() {
        assertThrows(IllegalArgumentException::class.java) {
            TransferCrypto.deriveSessionKeys(ByteArray(32), ByteArray(15), byteArrayOf(1), true)
        }
    }

    @Test
    fun nonceRejectsInvalidPrefixAndNegativeSequence() {
        assertThrows(IllegalArgumentException::class.java) {
            TransferCrypto.nonce(byteArrayOf(1, 2, 3), 0L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TransferCrypto.nonce(byteArrayOf(1, 2, 3, 4), -1L)
        }
    }

    @Test
    fun freshSessionSaltsAreDifferent() {
        assertNotEquals(
            TransferCrypto.newSessionSalt().toList(),
            TransferCrypto.newSessionSalt().toList()
        )
    }

    @Test
    fun truncatedEncryptedRecordIsRejected() {
        val key = ByteArray(32) { (it + 4).toByte() }
        val prefix = byteArrayOf(4, 3, 2, 1)
        val encrypted = ByteArrayOutputStream()
        TransferCrypto.secureOutput(encrypted, key, prefix).use { it.write("complete record".toByteArray()) }

        val truncated = encrypted.toByteArray().copyOf(encrypted.size() - 1)
        assertThrows(java.io.EOFException::class.java) {
            TransferCrypto.secureInput(ByteArrayInputStream(truncated), key, prefix).use { input ->
                while (input.read() >= 0) { }
            }
        }
    }

    @Test
    fun encryptedRecordWithUnexpectedSequenceIsRejected() {
        val key = ByteArray(32) { (it + 8).toByte() }
        val prefix = byteArrayOf(8, 7, 6, 5)
        val plaintext = "sequence-bound payload".toByteArray()
        val aadForWrongSequence = java.nio.ByteBuffer.allocate(8).putLong(1L).array()
        val ciphertext = TransferCrypto.encrypt(key, prefix, 1L, aadForWrongSequence, plaintext)
        val framed = ByteArrayOutputStream().apply {
            write(java.nio.ByteBuffer.allocate(4).putInt(ciphertext.size).array())
            write(ciphertext)
        }

        assertThrows(javax.crypto.AEADBadTagException::class.java) {
            TransferCrypto.secureInput(ByteArrayInputStream(framed.toByteArray()), key, prefix).use { input ->
                while (input.read() >= 0) { }
            }
        }
    }

}
