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

    @Test fun parseReadsValues() {
        val out = "MIRAGE_TZ=Africa/Algiers\nMIRAGE_AUTO=1\n"
        assertEquals("Africa/Algiers", SysTime.parse(out, "MIRAGE_TZ"))
        assertEquals("1", SysTime.parse(out, "MIRAGE_AUTO"))
        assertNull(SysTime.parse("MIRAGE_AUTO=null", "MIRAGE_AUTO"))
        assertNull(SysTime.parse(null, "MIRAGE_TZ"))
    }
}
