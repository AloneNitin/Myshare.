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
    val durationMs: Long
)

object HistoryStore {
    private const val PREFS = "myshare_history"
    private const val KEY = "entries"
    private const val MAX = 200
    private val lock = Any()

    fun load(context: Context): List<HistoryEntry> {
        synchronized(lock) {
            return read(context)
        }
    }

    fun add(context: Context, entry: HistoryEntry) {
        synchronized(lock) {
            val list = ArrayList<HistoryEntry>()
            list.add(entry)
            list.addAll(read(context))
            write(context, list.take(MAX))
        }
    }


    fun remove(context: Context, entry: HistoryEntry) {
        synchronized(lock) {
            val remaining = read(context).filterNot {
                it.time == entry.time &&
                    it.direction == entry.direction &&
                    it.peer == entry.peer &&
                    it.firstName == entry.firstName &&
                    it.count == entry.count &&
                    it.totalBytes == entry.totalBytes &&
                    it.status == entry.status &&
                    it.durationMs == entry.durationMs
            }
            write(context, remaining)
        }
    }

    fun clear(context: Context) {
        synchronized(lock) {
            prefs(context).edit().remove(KEY).apply()
        }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun read(context: Context): List<HistoryEntry> {
        val raw = prefs(context).getString(KEY, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                HistoryEntry(
                    time = o.getLong("time"),
                    direction = o.getString("direction"),
                    peer = o.getString("peer"),
                    firstName = o.getString("firstName"),
                    count = o.getInt("count"),
                    totalBytes = o.getLong("totalBytes"),
                    status = o.getString("status"),
                    durationMs = o.getLong("durationMs")
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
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
            array.put(o)
        }
        prefs(context).edit().putString(KEY, array.toString()).apply()
    }
}
