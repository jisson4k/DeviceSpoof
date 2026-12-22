package com.devicespoof.module

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocksTest {
    @Test
    fun locksWinOverProfile() {
        val f = hashMapOf("timezone" to "Europe/Paris", "locale" to "fr-FR", "imei" to "1")
        Locks.overlay(f, Locks.make("Africa/Algiers", "en-US", false))
        assertEquals("Africa/Algiers", f["timezone"])
        assertEquals("en-US", f["locale"])
        assertEquals("1", f["imei"])
        assertFalse(f.containsKey("_tw_apps"))
    }

    @Test
    fun onlyTimeLocked() {
        val f = hashMapOf("timezone" to "Europe/Paris", "locale" to "fr-FR")
        Locks.overlay(f, Locks.make("America/New_York", null, true))
        assertEquals("America/New_York", f["timezone"])
        assertEquals("fr-FR", f["locale"])
        assertEquals("1", f["_tw_apps"])
    }

    @Test
    fun emptyLocksChangeNothing() {
        val f = hashMapOf("timezone" to "Europe/Paris")
        Locks.overlay(f, JSONObject())
        assertEquals("Europe/Paris", f["timezone"])
    }

    @Test
    fun tagsAreShellSafe() {
        assertTrue(Locks.validTag("en-US"))
        assertTrue(Locks.validTag("zh-Hans-CN"))
        assertFalse(Locks.validTag("en'; reboot"))
        assertFalse(Locks.validTag(""))
        assertTrue(SysLocale.setScript("/data/app/x/base.apk", "ar-DZ").contains("LocaleTool 'ar-DZ'"))
    }

    @Test
    fun dataPlumbingSeesRealNetwork() {
        assertTrue(Gen.isDataPlumbing(1000, "system_server", false))
        assertTrue(Gen.isDataPlumbing(1073, "com.android.networkstack.process", false))
        assertTrue(Gen.isDataPlumbing(10150, "com.google.android.networkstack", false))
        // apps, status bar, Settings, eSIM LPA keep the fake towers phone-wide
        assertFalse(Gen.isDataPlumbing(10123, "com.google.android.apps.tycho", false))
        assertFalse(Gen.isDataPlumbing(10050, "com.android.systemui", false))
        assertFalse(Gen.isDataPlumbing(1000, "com.android.settings", false))
        assertFalse(Gen.isDataPlumbing(10077, "com.google.android.euicc", false))
        // data guard tripped: other system callers read the real network too, apps still fake
        assertTrue(Gen.isDataPlumbing(1001, "com.android.stk", true))
        assertFalse(Gen.isDataPlumbing(10123, "com.google.android.apps.tycho", true))
        assertFalse(Gen.isDataPlumbing(1000, "com.android.settings", true))
    }
}
