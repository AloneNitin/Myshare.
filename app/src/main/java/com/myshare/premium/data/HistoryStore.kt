package com.myshare.premium.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class HistoryEntry(
    val time: Long,
    val direction: String,
    val peer: String,
    val firstName: String,
    val count: Int,
    val totalBytes: Long,
    val status: String,
    val durationMs: Long,
    val fileNames: List<String> = listOf(firstName)
)

object HistoryStore {
    private const val PREFS = "myshare_history"
    private const val KEY = "entries"
    private const val MAX = 200
    private val lock = Any()

    fun load(context: Context): List<HistoryEntry> {
        synchronized(lock) { return read(context) }
    }

    fun add(context: Context, entry: HistoryEntry) {
        synchronized(lock) {
            val previous = read(context)
            // HistoryScreen uses time as its stable LazyColumn key. Ensure two
            // transfers recorded in the same millisecond never create duplicate keys.
            val timestamp = uniqueHistoryTimestamp(entry.time, previous.map { it.time })
            val list = ArrayList<HistoryEntry>()
            list.add(entry.copy(time = timestamp))
            list.addAll(previous)
            write(context, list.take(MAX))
        }
    }

    fun remove(context: Context, entry: HistoryEntry) {
        synchronized(lock) {
            val remaining = read(context).toMutableList()
            val index = remaining.indexOfFirst {
                it.time == entry.time && it.direction == entry.direction &&
                    it.peer == entry.peer && it.firstName == entry.firstName &&
                    it.count == entry.count && it.totalBytes == entry.totalBytes &&
                    it.status == entry.status && it.durationMs == entry.durationMs &&
                    it.fileNames == entry.fileNames
            }
            if (index >= 0) remaining.removeAt(index)
            write(context, remaining)
        }
    }

    fun clear(context: Context) {
        synchronized(lock) { prefs(context).edit().remove(KEY).apply() }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun read(context: Context): List<HistoryEntry> {
        val raw = prefs(context).getString(KEY, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                try {
                    val o = array.getJSONObject(i)
                    val firstName = o.optString("firstName", "file").ifBlank { "file" }
                    val namesArray = o.optJSONArray("fileNames")
                    val names = if (namesArray == null) listOf(firstName) else
                        (0 until namesArray.length()).map { namesArray.optString(it, "file") }
                            .filter { it.isNotBlank() }
                    HistoryEntry(
                        time = o.getLong("time"),
                        direction = o.getString("direction"),
                        peer = o.getString("peer"),
                        firstName = firstName,
                        count = o.getInt("count").coerceAtLeast(0),
                        totalBytes = o.getLong("totalBytes").coerceAtLeast(0L),
                        status = o.getString("status"),
                        durationMs = o.getLong("durationMs").coerceAtLeast(0L),
                        fileNames = names.ifEmpty { listOf(firstName) }
                    )
                } catch (_: Exception) { null }
            }.let { parsed ->
                // Repair duplicate timestamps written by older app versions too,
                // so every displayed row has a stable, unique Compose key.
                val usedTimes = mutableListOf<Long>()
                parsed.map { entry ->
                    val timestamp = uniqueHistoryTimestampPreservingOrder(entry.time, usedTimes)
                    usedTimes.add(timestamp)
                    entry.copy(time = timestamp)
                }
            }.sortedByDescending { it.time }
        } catch (_: Exception) { emptyList() }
    }

    private fun write(context: Context, list: List<HistoryEntry>) {
        val array = JSONArray()
        for (e in list) {
            val o = JSONObject()
            o.put("time", e.time)
            o.put("direction", e.direction)
            o.put("peer", e.peer)
            o.put("firstName", e.firstName)
            o.put("count", e.count)
            o.put("totalBytes", e.totalBytes)
            o.put("status", e.status)
            o.put("durationMs", e.durationMs)
            val names = JSONArray()
            e.fileNames.forEach(names::put)
            o.put("fileNames", names)
            array.put(o)
        }
        prefs(context).edit().putString(KEY, array.toString()).apply()
    }
}


/**
 * Give every history row a unique, increasing timestamp. The fallback loop
 * also handles imported/legacy records that already contain duplicate times.
 */
internal fun uniqueHistoryTimestamp(requested: Long, existing: List<Long>): Long {
    val used = existing.toHashSet()
    val latest = existing.maxOrNull()
    var candidate = if (latest == null || requested > latest) requested
        else if (latest < Long.MAX_VALUE) latest + 1L else requested
    while (candidate in used) {
        candidate = if (candidate == Long.MAX_VALUE) Long.MIN_VALUE else candidate + 1L
    }
    return candidate
}

/** Resolve legacy duplicate timestamps without moving an older row ahead of newer rows. */
internal fun uniqueHistoryTimestampPreservingOrder(requested: Long, existing: List<Long>): Long {
    val used = existing.toHashSet()
    var candidate = requested
    while (candidate in used) {
        candidate = if (candidate == Long.MIN_VALUE) Long.MAX_VALUE else candidate - 1L
    }
    return candidate
}
