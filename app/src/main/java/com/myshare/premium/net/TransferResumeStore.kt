package com.myshare.premium.net

import android.content.Context
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

/**
 * Private staging area for interrupted inbound transfers.
 * A partial file is identified by the stable transfer ID and file metadata.
 */
internal class TransferResumeStore(context: Context) {
    private val directory = File(context.applicationContext.filesDir, "transfer_resume").apply {
        if (!exists() && !mkdirs()) throw IOException("Could not create resume directory")
        if (!isDirectory || !canWrite()) {
            throw IOException("Transfer resume storage is not writable")
        }
        // Remove abandoned partials so repeated interrupted transfers cannot fill app storage forever.
        val expiry = System.currentTimeMillis() - PARTIAL_RETENTION_MS
        listFiles()?.forEach { file ->
            if (file.isFile && (file.name.endsWith(".part") || file.name.endsWith(".part.done")) && file.lastModified() < expiry) {
                file.delete()
            }
        }
    }

    fun partial(transferId: String, index: Int, name: String, size: Long): File {
        require(transferId.matches(Regex("[a-f0-9]{64}"))) { "Invalid transfer ID" }
        require(index in 0..499 && size >= 0L) { "Invalid resume metadata" }
        val identity = "$transferId|$index|$name|$size".toByteArray(Charsets.UTF_8)
        val key = MessageDigest.getInstance("SHA-256").digest(identity)
            .joinToString("") { "%02x".format(it) }
        return File(directory, "$key.part")
    }

    fun validOffset(file: File, expectedSize: Long): Long {
        if (!file.exists()) {
            completionMarker(file).delete()
            return 0L
        }
        val offset = validatedOffset(file.length(), expectedSize)
        if (offset == null) {
            remove(file)
            return 0L
        }
        return offset
    }

    /**
     * A completed file stays in staging until every file in its batch is saved.
     * This prevents a retry after a later-file interruption from saving duplicates.
     */
    fun isCompleted(file: File, expectedSize: Long): Boolean =
        file.isFile && file.length() == expectedSize && completionMarker(file).let { marker ->
            marker.isFile && marker.length() == 1L && FileInputStream(marker).use { it.read() == 1 && it.read() == -1 }
        }

    fun markCompleted(file: File) {
        if (file.parentFile?.canonicalFile != directory.canonicalFile) {
            throw IOException("Invalid transfer resume file location")
        }
        val marker = completionMarker(file)
        FileOutputStream(marker).use { output ->
            output.write(1)
            output.fd.sync()
        }
    }

    private fun completionMarker(file: File): File =
        File(file.parentFile, file.name + ".done")

    internal companion object {
        /**
         * Returns the resumable prefix length, or null when disk metadata is unsafe.
         * Kept pure so boundary cases can be tested without an Android device.
         */
        fun validatedOffset(length: Long, expectedSize: Long): Long? {
            if (length < 0L || expectedSize < 0L || length > expectedSize) return null
            return length
        }

        const val PARTIAL_RETENTION_MS = 14L * 24L * 60L * 60L * 1000L
    }

    fun append(file: File): FileOutputStream {
        if (file.parentFile?.canonicalFile != directory.canonicalFile) {
            throw IOException("Invalid transfer resume file location")
        }
        return FileOutputStream(file, true)
    }

    fun digestExisting(file: File): MessageDigest {
        val digest = MessageDigest.getInstance("SHA-256")
        if (file.exists()) {
            FileInputStream(file).use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                }
            }
        }
        return digest
    }

    fun copyTo(file: File, output: java.io.OutputStream) {
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                output.write(buffer, 0, n)
            }
        }
    }

    fun remove(file: File) {
        // Cleanup is best-effort: a verified, saved file must remain successful
        // even if the OS temporarily refuses to remove its staging file.
        if (file.exists()) file.delete()
        completionMarker(file).delete()
    }

}
