package com.devicespoof.module

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusTest {
    @Test fun beatGroupsAndNames() {
        val stats = linkedMapOf("build" to intArrayOf(5, 0), "sim" to intArrayOf(2, 1), "net" to intArrayOf(0, 3), "hw" to intArrayOf(0, 0))
        val o = JSONObject(Status.beatJson("com.x", "own", stats, listOf("sim: TelephonyManager.getImei"), 12))
        assertEquals("com.x", o.getString("p"))
        assertEquals("own", o.getString("prof"))
        assertEquals(12, o.getInt("n"))
        val g = o.getJSONObject("g")
        assertEquals("ok", g.getString("build"))
        assertEquals("part", g.getString("sim"))
        assertEquals("fail", g.getString("net"))
        assertEquals("off", g.getString("hw"))
        assertFalse(g.has("towers"))
        assertEquals(1, o.getJSONArray("e").length())
    }

    @Test fun magicNames() {
        assertTrue(Status.isOurs(Status.BEAT + "{}"))
        assertTrue(Status.isOurs(Status.READ + "1"))
        assertFalse(Status.isOurs("device_name"))
        assertFalse(Status.isOurs(null))
    }
}
