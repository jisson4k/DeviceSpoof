package com.devicespoof.module

import android.content.ContentResolver
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

/**
 * Live read monitor, app-process side: each fake value a hooked app is served is counted and sent to
 * the Mirage app in small batches.
 *
 * 6.1.0: off by default. The hooks call [record] only while the Live monitor screen is open (the app
 * publishes `_mon=1` in the locks, see [Locks.monitorOn]), so a phone that never opens that screen
 * never starts the flusher thread.
 *
 * 6.1.2: the batch goes to the module's own ContentProvider (ConfigProvider, method "monitor_event").
 * 6.1.1 sent it to system_server through the Settings provider, so with the System framework not in
 * scope nothing ever arrived. The provider lives in the Mirage app, so a hooked app reaches it with a
 * plain contentResolver.call. The first batch leaves after [FIRST_MS] so a new read shows up fast;
 * later batches keep the low-heat 30 s rhythm.
 */
object Monitor {
    const val EVENTS = "mirage_ev:"

    /** How often a later batch may be sent. */
    private const val BATCH_MS = 30_000L
    /** Delay before the first batch: a new event should show up without a 30 s wait. */
    private const val FIRST_MS = 3_000L
    /** Batches with no new event before the thread gives up (2 minutes). */
    private const val IDLE_BATCHES = 4

    private val lock = Any()
    /** "where|key" -> [count, value, first time] */
    private val pending = LinkedHashMap<String, Triple<IntArray, String, Long>>()
    @Volatile private var flusher: Thread? = null
    private var pkgName = ""
    private var profileId = ""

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
            var first = true
            while (flusher === Thread.currentThread()) {
                try {
                    Thread.sleep(if (first) FIRST_MS else BATCH_MS)
                    first = false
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
                    send(r, batch)
                } catch (_: InterruptedException) {
                    return@Thread
                } catch (_: Throwable) {
                }
            }
        }.apply { isDaemon = true; name = "mirage-monitor" }
        flusher = me
        me.start()
    }

    /** One batch over the module provider; the Settings channel stays as the fallback. */
    private fun send(cr: ContentResolver, batch: String) {
        val ok = try {
            cr.call(Uri.parse("content://${SpoofSchema.AUTHORITY}"), "monitor_event", batch, null) != null
        } catch (_: Throwable) {
            false
        }
        if (ok) return
        try {
            android.provider.Settings.Global.getString(cr, EVENTS + batch)
        } catch (_: Throwable) {
        }
    }

    private fun drain(): String? = synchronized(lock) {
        if (pending.isEmpty()) return null
        val rows = ArrayList<Array<String>>()
        for ((k, v) in pending) {
            val i = k.indexOf('|')
            rows.add(arrayOf(v.third.toString(), k.substring(0, i), k.substring(i + 1), v.second, v.first[0].toString()))
        }
        pending.clear()
        encode(pkgName, profileId, rows)
    }

    /** Pure (unit-tested): one batch `{"p":pkg,"prof":id,"ev":[[time,where,key,value,count],..]}`. */
    fun encode(pkg: String, prof: String, rows: List<Array<String>>): String {
        val arr = JSONArray()
        for (r in rows) {
            arr.put(
                JSONArray().put(r[0].toLongOrNull() ?: 0L).put(r[1]).put(r[2]).put(r[3])
                    .put(r[4].toIntOrNull() ?: 1)
            )
        }
        return JSONObject().put("p", pkg).put("prof", prof).put("ev", arr).toString()
    }

    /** Pure (unit-tested): the JSON a batch carries, split back into rows the UI can draw. */
    fun decode(batch: String): List<Array<String>> = try {
        val o = JSONObject(batch)
        val out = ArrayList<Array<String>>()
        val ev = o.optJSONArray("ev") ?: JSONArray()
        for (i in 0 until ev.length()) {
            val e = ev.optJSONArray(i) ?: continue
            out.add(
                arrayOf(
                    o.optString("p", "?").let { p -> if (p.contains('#')) p else "$p#${o.optString("prof", "")}" },
                    e.optLong(0).toString(),
                    e.optString(1),
                    e.optString(2),
                    e.optString(3),
                    e.optInt(4).toString()
                )
            )
        }
        out
    } catch (_: Throwable) {
        emptyList()
    }
}
