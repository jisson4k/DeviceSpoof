package com.devicespoof.module

import android.content.ContentResolver
import android.os.Bundle
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Live status channel. Every hooked process reports which spoof groups it installed ("beat").
 * Beats travel through the Settings provider, which lives in system_server where Mirage already
 * hooks ContentProvider.Transport.call: a Settings.Global read of "mirage_beat:<json>" is stored there,
 * and Mirage reads all of them back with "mirage_status:<nonce>". Names are unique per call, so the
 * client-side Settings cache never serves an old answer, and the real provider is never asked.
 */
object Status {
    const val BEAT = "mirage_beat:"
    const val READ = "mirage_status:"

    /** Spoof groups a process reports, in display order. */
    val GROUPS = listOf("build", "hw", "ids", "sim", "towers", "net", "location")

    /** system_server side: process key -> beat JSON (with receive time). */
    private val beats = ConcurrentHashMap<String, String>()

    fun isOurs(name: String?): Boolean = name != null && (name.startsWith(BEAT) || name.startsWith(READ))

    /** system_server: answer a magic name. Returns the Bundle the provider call should return. */
    fun handle(name: String): Bundle {
        val out = Bundle()
        if (name.startsWith(BEAT)) {
            store(name.substring(BEAT.length))
            out.putString("value", "ok")
        } else {
            out.putString("value", snapshot())
        }
        return out
    }

    /** Stores a beat (system_server; also used directly for system_server's own beat). */
    fun store(json: String) {
        try {
            val o = JSONObject(json)
            val key = o.optString("p", "?")
            o.put("rx", System.currentTimeMillis())
            beats[key] = o.toString()
            // keep it small: drop the oldest when an enormous number of processes reported
            if (beats.size > 400) {
                val oldest = beats.entries.minByOrNull { JSONObject(it.value).optLong("rx") }?.key
                if (oldest != null) beats.remove(oldest)
            }
        } catch (_: Throwable) {
        }
    }

    fun snapshot(): String {
        val all = JSONObject()
        for ((k, v) in beats) try { all.put(k, JSONObject(v)) } catch (_: Throwable) {}
        return JSONObject().put("server", true).put("now", System.currentTimeMillis()).put("beats", all).toString()
    }

    /** Pure (unit-tested): beat JSON from per-group hook counts {group -> [ok, failed]}. */
    fun beatJson(pkg: String, profile: String, stats: Map<String, IntArray>, errors: List<String>, fields: Int): String {
        val g = JSONObject()
        for (grp in GROUPS) {
            val s = stats[grp] ?: continue
            g.put(grp, when {
                s[0] > 0 && s[1] == 0 -> "ok"
                s[0] > 0 -> "part"
                s[1] > 0 -> "fail"
                else -> "off"
            })
        }
        val e = org.json.JSONArray()
        errors.take(6).forEach { e.put(it.take(160)) }
        return JSONObject().put("p", pkg).put("prof", profile).put("t", System.currentTimeMillis())
            .put("n", fields).put("g", g).put("e", e).toString()
    }

    /** Hooked process: send a beat once the app has a Context (background thread, gives up after 30 s). */
    fun sendWhenReady(json: String) {
        Thread {
            try {
                val at = Class.forName("android.app.ActivityThread")
                val cur = at.getMethod("currentApplication")
                var cr: ContentResolver? = null
                for (i in 0 until 60) {
                    cr = (cur.invoke(null) as? android.app.Application)?.contentResolver
                    if (cr != null) break
                    Thread.sleep(500)
                }
                if (cr != null) android.provider.Settings.Global.getString(cr, BEAT + json)
            } catch (_: Throwable) {
            }
        }.apply { isDaemon = true; name = "mirage-beat" }.start()
    }

    /** Mirage app: read every beat; null when the system_server hooks aren't running. */
    fun read(cr: ContentResolver): JSONObject? = try {
        val raw = android.provider.Settings.Global.getString(cr, READ + System.nanoTime())
        if (raw.isNullOrEmpty()) null else JSONObject(raw).takeIf { it.optBoolean("server") }
    } catch (_: Throwable) {
        null
    }
}
