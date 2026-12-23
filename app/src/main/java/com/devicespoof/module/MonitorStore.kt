package com.devicespoof.module

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 6.1.2: the live-monitor ring, kept in the Mirage app itself. Hooked apps send a batch to
 * ConfigProvider ("monitor_event"), the provider appends it here, and the Live monitor screen reads it
 * back. No System framework hook is needed for the monitor to work.
 *
 * The ring holds at most [MAX] rows and is written only while the monitor flag is on.
 */
object MonitorStore {
    private const val FILE = "mirage_monitor"
    private const val ROWS = "rows"
    private const val SEQ = "seq"
    private const val MAX = 400
    const val METHOD = "monitor_event"
    const val CLEAR = "monitor_clear"

    /** Appends one batch (`{"p":..,"ev":[[time,where,key,value,count],..]}`). True when stored. */
    @Synchronized fun append(ctx: Context, batch: String): Boolean {
        if (!Locks.monitorOn(ctx)) return false
        val sp = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val rows = try {
            JSONArray(sp.getString(ROWS, "[]") ?: "[]")
        } catch (_: Throwable) {
            JSONArray()
        }
        var seq = sp.getLong(SEQ, 0L)
        for (row in Monitor.decode(batch)) {
            seq++
            rows.put(
                JSONArray().put(seq).put(row[1].toLongOrNull() ?: System.currentTimeMillis())
                    .put(row[0]).put(row[2]).put(row[3]).put(row[4]).put(row[5].toIntOrNull() ?: 1)
            )
        }
        while (rows.length() > MAX) {
            val keep = JSONArray()
            for (i in rows.length() - MAX until rows.length()) keep.put(rows.optJSONArray(i))
            return sp.edit().putString(ROWS, keep.toString()).putLong(SEQ, seq).commit()
        }
        return sp.edit().putString(ROWS, rows.toString()).putLong(SEQ, seq).commit()
    }

    /** Same shape as Status.eventsSince: {"server":true,"seq":n,"ev":[[seq,time,pkg,where,key,value,count]]}. */
    @Synchronized fun readSince(ctx: Context, since: Long): JSONObject {
        val sp = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val rows = try {
            JSONArray(sp.getString(ROWS, "[]") ?: "[]")
        } catch (_: Throwable) {
            JSONArray()
        }
        val out = JSONArray()
        var max = since
        for (i in 0 until rows.length()) {
            val r = rows.optJSONArray(i) ?: continue
            val s = r.optLong(0)
            if (s > max) max = s
            if (s > since) out.put(r)
        }
        return JSONObject().put("server", true).put("local", true).put("seq", max).put("ev", out)
    }

    fun clear(ctx: Context) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().remove(ROWS).remove(SEQ).commit()
    }
}
