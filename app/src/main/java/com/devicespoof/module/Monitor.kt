package com.devicespoof.module

import android.content.ContentResolver
import org.json.JSONArray
import org.json.JSONObject

/**
 * Live read monitor, app-process side: each fake value a hooked app is served is counted and sent to
 * system_server in small batches.
 *
 * 6.1.0: off by default. The hooks call [record] only while the Live monitor screen is open (the app
 * publishes `_mon=1` in the locks, see [Locks.monitorOn]), so a phone that never opens that screen
 * never starts the flusher thread. The flusher batches every 30 s and stops itself after two idle
 * minutes, so a background app costs nothing.
 */
object Monitor {
    const val EVENTS = "mirage_ev:"
    /** How often a batch may be sent: much less often than 6.0.0, when it was 4 s. */
    private const val BATCH_MS = 30_000L
    /** Batches with no new event before the thread gives up (2 minutes). */
    private const val IDLE_BATCHES = 4

    private val lock = Any()
    /** "where|key" -> [count, value, first time] */
    private val pending = LinkedHashMap<String, Triple<IntArray, String, Long>>()
    @Volatile private var flusher: Thread? = null
    private var pkgName = ""

    /** True after [record] was called with monitoring on; false again once the thread gave up. */
    val running: Boolean get() = flusher != null

    fun record(pkg: String, where: String, key: String, value: String) {
        synchronized(lock) {
            pkgName = pkg
            val k = "$where|$key"
            val cur = pending[k]
            if (cur != null) cur.first[0]++ else if (pending.size < 200) pending[k] = Triple(intArrayOf(1), value.take(40), System.currentTimeMillis())
        }
        if (flusher == null) start()
    }

    /** Stops the flusher and drops what is not sent yet (monitor screen closed). */
    fun stop() {
        val t = flusher
        flusher = null
        synchronized(lock) { pending.clear() }
        try { t?.interrupt() } catch (_: Throwable) {}
    }

    @Synchronized private fun start() {
        if (flusher != null) return
        val me = Thread {
            var cr: ContentResolver? = null
            var idle = 0
            while (flusher === Thread.currentThread()) {
                try {
                    Thread.sleep(BATCH_MS)
                    if (cr == null) cr = try {
                        (Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null) as? android.app.Application)?.contentResolver
                    } catch (_: Throwable) { null }
                    val batch = drain()
                    if (batch == null) {
                        // nothing to send: stop the thread instead of waking up forever
                        if (++idle >= IDLE_BATCHES) { flusher = null; return@Thread }
                        continue
                    }
                    idle = 0
                    val r = cr ?: continue
                    android.provider.Settings.Global.getString(r, EVENTS + batch)
                } catch (_: InterruptedException) {
                    return@Thread
                } catch (_: Throwable) {
                }
            }
        }.apply { isDaemon = true; name = "mirage-monitor" }
        flusher = me
        me.start()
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
