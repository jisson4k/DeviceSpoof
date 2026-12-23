package com.devicespoof.module

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 6.1.2 bug 4: the live-monitor batch format must survive encode -> decode, and keep the batching. */
class MonitorTest {
    @Test fun encodeDecodeRoundTrip() {
        val batch = Monitor.encode(
            "com.example.app", "p1",
            listOf(
                arrayOf("1700000000000", "Build.getModel", "model", "Pixel 8", "3"),
                arrayOf("1700000000001", "TelephonyManager.getImei", "imei", "357000000000000", "1")
            )
        )
        val o = JSONObject(batch)
        assertEquals("com.example.app", o.optString("p"))
        assertEquals("p1", o.optString("prof"))
        assertEquals(2, o.optJSONArray("ev")!!.length())

        val rows = Monitor.decode(batch)
        assertEquals(2, rows.size)
        assertEquals("com.example.app#p1", rows[0][0])
        assertEquals("Build.getModel", rows[0][2])
        assertEquals("model", rows[0][3])
        assertEquals("Pixel 8", rows[0][4])
        assertEquals("3", rows[0][5])
        assertEquals("TelephonyManager.getImei", rows[1][2])
    }

    @Test fun batchingMergesTheSameRead() {
        // the same where|key counts up in one batch instead of one row per read (low heat)
        val rows = Monitor.decode(
            Monitor.encode("p", "", listOf(arrayOf("1", "Build.getModel", "model", "Pixel 8", "7")))
        )
        assertEquals(1, rows.size)
        assertEquals("7", rows[0][5])
        assertEquals("p#", rows[0][0])
    }

    @Test fun decodeIgnoresGarbage() {
        assertTrue(Monitor.decode("not json").isEmpty())
        assertTrue(Monitor.decode("{}").isEmpty())
    }
}
