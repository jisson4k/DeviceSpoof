package com.devicespoof.module

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfilesTest {
    @Test fun addedTakesNextFreeId() {
        val ap = Profiles.AppProfiles("p0", 1, listOf(Profiles.Profile("p0", "Main")))
        val a = Profiles.added(ap, "Two")
        assertEquals("p1", a.list.last().id)
        val b = Profiles.added(a, "Three")
        assertEquals("p2", b.list.last().id)
        assertEquals(3, b.list.size)
    }

    @Test fun rerollKeepsModelNewIds() {
        val base = mapOf("brand" to "samsung", "model" to "SM-S938B", "imei" to "350000000000000", "android_id" to "0123456789abcdef", "sim_operator" to "60301", "subscriber_id" to "603010000000000", "_profile" to "p0")
        val r = Profiles.rerolledFull(base)
        assertEquals("SM-S938B", r["model"])
        assertNotEquals(base["imei"], r["imei"])
        assertNotEquals(base["android_id"], r["android_id"])
        assertTrue(r["subscriber_id"]!!.startsWith("60301"))
        assertFalse(r.containsKey("_profile"))
    }

    @Test fun profilesLayerOnSystemWide() {
        val sys = mapOf("model" to "SM-A366W", "imei" to "350000000000001", "android_id" to "aaaaaaaaaaaaaaaa", "gps_lat" to "30.0")
        val prof = mapOf("model" to "OLD", "imei" to "999", "android_id" to "bbbbbbbbbbbbbbbb", "gps_lat" to "25.2")
        val f = Profiles.layered(sys, prof, "p2")
        assertEquals("SM-A366W", f["model"]); assertEquals("350000000000001", f["imei"])
        assertEquals("bbbbbbbbbbbbbbbb", f["android_id"]); assertEquals("25.2", f["gps_lat"]); assertEquals("p2", f["_profile"])
        val n = Profiles.rerolled(sys)
        assertEquals(setOf("android_id", "gps_lat"), n.keys); assertNotEquals(sys["android_id"], n["android_id"])
    }

    @Test fun ownOverridesWinOnlyWhenSet() {
        val sys = mapOf("imei" to "350000000000001", "serial" to "SYS")
        val f = Profiles.layered(sys, mapOf("own.imei" to "351111111111111", "own.serial" to ""), "p1")
        assertEquals("351111111111111", f["imei"]); assertEquals("SYS", f["serial"]); assertFalse(f.containsKey("own.imei"))
    }

    @Test fun archiveScriptParts() {
        val a = Backup.archiveScript("com.x", "p1", false, "/out")
        assertTrue(a.contains("/data/adb/mirage/sandbox/com.x/p1/data"))
        assertTrue(a.contains("/out/obb.tar"))
        val b = Backup.archiveScript("com.x", "p0", true, "/out")
        assertTrue(b.contains("am force-stop 'com.x'"))
        assertTrue(b.contains("-C '/data/user/0' 'com.x'"))
    }

    @Test fun scriptsAreSafe() {
        val s = Profiles.switchScript("com.example.app", "p0", "p1")
        assertTrue(s.contains("P='com.example.app'"))
        assertTrue(s.contains("/data/adb/mirage/sandbox/com.example.app"))
        assertTrue(s.contains("MIRAGE_OK"))
        assertFalse(Profiles.safe("com.x; rm -rf /", "p1"))
        assertFalse(Profiles.safe("com.x", "../p1"))
        try { Profiles.deleteScript("com.x", "p0"); throw AssertionError("p0 must not be deletable") } catch (_: IllegalArgumentException) {}
        assertTrue(Profiles.deleteScript("com.x", "p3").contains("/com.x/p3"))
    }

    @Test fun pickForKeepsMappingOrMakesNewWhenMainTaken() {
        val ids = listOf("p0", "p1")
        assertEquals("p1", Profiles.pickFor("p1", ids, listOf("p0")))
        assertEquals("p0", Profiles.pickFor(null, ids, emptyList()))
        assertEquals("p0", Profiles.pickFor("p9", ids, listOf("p1")))
        assertEquals(null, Profiles.pickFor(null, ids, listOf("p0")))
        assertEquals(null, Profiles.pickFor("p9", ids, listOf("p0")))
    }
}
