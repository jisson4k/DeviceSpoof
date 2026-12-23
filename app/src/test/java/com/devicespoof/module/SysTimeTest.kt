package com.devicespoof.module

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SysTimeTest {
    @Test fun validZones() {
        assertTrue(SysTime.valid("America/New_York"))
        assertTrue(SysTime.valid("America/Argentina/Buenos_Aires"))
        assertTrue(SysTime.valid("Etc/GMT+5"))
        assertTrue(SysTime.valid("UTC"))
        assertFalse(SysTime.valid(""))
        assertFalse(SysTime.valid(null))
        assertFalse(SysTime.valid("America/New_York'; reboot"))
        assertFalse(SysTime.valid("../etc"))
    }

    @Test fun setScriptTurnsAutoOffAndSetsZone() {
        val s = SysTime.setScript("America/New_York", "0")
        assertTrue(s.contains("settings put global auto_time_zone 0"))
        assertTrue(s.contains("suggest_manual_time_zone --zone_id 'America/New_York'"))
        assertTrue(s.contains("setprop persist.sys.timezone 'America/New_York'"))
        assertTrue(SysTime.setScript("Africa/Algiers", "1").contains("auto_time_zone 1"))
    }

    @Test(expected = IllegalArgumentException::class) fun setScriptRejectsBadZone() {
        SysTime.setScript("x; rm -rf /", "0")
    }

    @Test fun bootScriptKeepsTheLockedZone() {
        val s = SysTime.bootScript("America/New_York")
        assertTrue(s.startsWith("#!/system/bin/sh"))
        assertTrue(s.contains("auto_time_zone 0"))
        assertTrue(s.contains("setprop persist.sys.timezone 'America/New_York'"))
        assertTrue(s.contains("sys.boot_completed"))
        assertTrue(s.contains("tz.log"))
    }

    @Test(expected = IllegalArgumentException::class) fun bootScriptRejectsBadZone() {
        SysTime.bootScript("x; reboot")
    }

    /** 6.1.2 bug 2 fix A: the script checks for the app and the lock flag, restores, and deletes itself. */
    @Test fun bootScriptSelfChecksAndSelfDeletes() {
        val s = SysTime.bootScript("America/New_York", "app.mirage.zh")
        assertTrue("self-check on pm path", s.contains("pm path app.mirage.zh"))
        assertTrue("self-check on the lock flag", s.contains("[ ! -f /data/adb/mirage/tz.lock ]"))
        assertTrue("restores auto zone", s.contains("settings put global auto_time_zone 1"))
        assertTrue("restores auto time", s.contains("settings put global auto_time 1"))
        assertTrue("drops the property override", s.contains("resetprop --delete persist.sys.timezone"))
        assertTrue("self-delete", s.contains("rm -f /data/adb/service.d/99-mirage-tz.sh"))
        // the restore branch exits before the lock is applied again
        assertTrue(s.indexOf("rm -f /data/adb/service.d/99-mirage-tz.sh") < s.indexOf("auto_time_zone 0"))
    }

    /** 6.1.2 bug 2 fix C: each edition uses its own script name and its own package in the check. */
    @Test fun bootScriptIsPerEdition() {
        assertEquals("99-mirage-tz.sh", SysTime.scriptName("app.mirage.zh"))
        assertEquals("99-mirage-km-tz.sh", SysTime.scriptName("app.mirage.zh.km"))
        val km = SysTime.bootScript("Europe/Berlin", "app.mirage.zh.km")
        assertTrue(km.contains("pm path app.mirage.zh.km"))
        assertFalse(km.contains("pm path app.mirage.zh 2>"))
        assertTrue(km.contains("rm -f /data/adb/service.d/99-mirage-km-tz.sh"))
        assertFalse("KM must not touch the 6.x script", km.contains("99-mirage-tz.sh"))
    }

    /** 6.1.2 bug 2 fix B: turning the lock off produces the restore command list at once. */
    @Test fun lockOffRestoresAutoTime() {
        val s = SysTime.offScript(null, null)
        assertTrue(s.contains("settings put global auto_time_zone 1"))
        assertTrue(s.contains("settings put global auto_time 1"))
        assertTrue(s.contains("resetprop --delete persist.sys.timezone"))
        assertEquals(SysTime.restoreScript(), s)
        // with a saved real zone the same restore runs first, then the user's zone with auto time on
        val real = SysTime.offScript("Europe/Paris", "1")
        assertTrue(real.startsWith(SysTime.restoreScript()))
        assertTrue(real.contains("settings put global auto_time_zone 1"))
        assertTrue(real.contains("time_zone 'Europe/Paris'"))
    }

    @Test fun parseReadsValues() {
        val out = "MIRAGE_TZ=Africa/Algiers\nMIRAGE_AUTO=1\n"
        assertEquals("Africa/Algiers", SysTime.parse(out, "MIRAGE_TZ"))
        assertEquals("1", SysTime.parse(out, "MIRAGE_AUTO"))
        assertNull(SysTime.parse("MIRAGE_AUTO=null", "MIRAGE_AUTO"))
        assertNull(SysTime.parse(null, "MIRAGE_TZ"))
    }
}
