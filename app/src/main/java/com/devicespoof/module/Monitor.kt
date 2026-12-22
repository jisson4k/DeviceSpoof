package com.devicespoof.module

import android.content.ContentResolver
import org.json.JSONArray
import org.json.JSONObject

/**
 * Live read monitor, app-process side: each fake value a hooked app is served is counted and sent to
 * system_server in small batches (every 2 s at most, through the same Settings channel as [Status]).
 * The same (method, field) within one batch is sent once with a count, so busy apps don't slow down.
 */
object Monitor {
    const val EVENTS = "mirage_ev:"
    private val lock = Any()
    /** "where|key" -> [count, value, first time] */
    private val pending = LinkedHashMap<String, Triple<IntArray, String, Long>>()
    @Volatile private var flusher: Thread? = null
    private var pkgName = ""

    fun record(pkg: String, where: String, key: String, value: String) {
        synchronized(lock) {
            pkgName = pkg
            val k = "$where|$key"
            val cur = pending[k]
            if (cur != null) cur.first[0]++ else if (pending.size < 200) pending[k] = Triple(intArrayOf(1), value.take(40), System.currentTimeMillis())
        }
        if (flusher == null) start()
    }

    @Synchronized private fun start() {
        if (flusher != null) return
        flusher = Thread {
            var cr: ContentResolver? = null
            while (true) {
                try {
                    // 6.0.0 (C): one batch every 4 s keeps a busy app cheap
                    Thread.sleep(4000)
                    if (cr == null) cr = try {
                        (Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null) as? android.app.Application)?.contentResolver
                    } catch (_: Throwable) { null }
                    val r = cr ?: continue
                    val batch = drain() ?: continue
                    android.provider.Settings.Global.getString(r, EVENTS + batch)
                } catch (_: InterruptedException) {
                    return@Thread
                } catch (_: Throwable) {
                }
            }
        }.apply { isDaemon = true; name = "mirage-monitor" }
        flusher?.start()
    }

    private fun drain(): String? = synchronized(lock) {
        if (pending.isEmpty()) return null
        val arr = JSONArray()
        for ((k, v) in pending) {
            val i = k.indexOf('|')
            arr.put(JSONArray().put(v.third).put(k.substring(0, i)).put(k.substring(i + 1)).put(v.second).put(v.first[0]))
        }
        pending.clear()
        JSONObject().put("p", pkgName).put("ev", arr).toString()
    }
}
