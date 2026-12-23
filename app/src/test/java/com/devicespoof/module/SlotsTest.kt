package com.devicespoof.module

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mirage 6.0.0, item E.9: slot paths, live paths, labels and scripts. */
class SlotsTest {
    @Test fun slotPathsFollowTheSpec() {
        assertEquals("/data/adb/mirage/sbx/tiktok/p1", Slots.dir("tiktok", "p1"))
        assertEquals("/data/adb/mirage/sbx/tiktok/p1/ce", Slots.part("tiktok", "p1", "ce"))
        assertEquals("/data/adb/mirage/sbx/tiktok/p1/de", Slots.part("tiktok", "p1", "de"))
        assertEquals("/data/adb/mirage/sbx/tiktok/p1/ext", Slots.part("tiktok", "p1", "ext"))
        assertEquals("/data/adb/mirage/sbx/tiktok/p1/obb", Slots.part("tiktok", "p1", "obb"))
        assertEquals("/data/adb/mirage/sbx/tiktok/p1/media", Slots.part("tiktok", "p1", "media"))
    }

    @Test fun livePathsAreTheAppDataPaths() {
        assertEquals("/data/user/0/com.zhiliaoapp.musically", Slots.live("com.zhiliaoapp.musically", "ce"))
        assertEquals("/data/user_de/0/com.zhiliaoapp.musically", Slots.live("com.zhiliaoapp.musically", "de"))
        assertTrue(Slots.live("pkg", "ext").endsWith("/Android/data/pkg"))
        assertTrue(Slots.live("pkg", "obb").endsWith("/Android/obb/pkg"))
        assertTrue(Slots.live("pkg", "media").endsWith("/Android/media/pkg"))
    }

    @Test fun labelsMatchThePart() {
        assertEquals("u:object_r:app_data_file:s0", Slots.label("ce"))
        assertEquals("u:object_r:de_data_file:s0", Slots.label("de"))
        assertEquals("u:object_r:media_rw_data_file:s0", Slots.label("ext"))
    }

    @Test fun unsafeNamesAreRefused() {
        assertFalse(Slots.safe("../evil", "p1"))
        assertFalse(Slots.safe("pkg", "p1; rm -rf /"))
        assertTrue(Slots.safe("com.example.app", "p12"))
    }

    @Test fun bindScriptStopsOnlyThatAppAndVerifiesTheStamp() {
        val s = Slots.bindScript("com.example.app", "p0", "p1", 10123)
        assertTrue(s.contains("am force-stop 'com.example.app'"))
        assertTrue(s.contains("pidof 'com.example.app'"))
        assertTrue(s.contains("mount --bind"))
        assertTrue(s.contains("nsenter -t 1 -m"))
        assertTrue(s.contains("MIRAGE_MODE=bind"))
        assertTrue(s.contains("MIRAGE_PROFILE=p1"))
        assertTrue(s.contains("verify stamp"))
        assertFalse(s.contains("com.other.app"))
    }

    @Test fun bootScriptBindsOnlySafePinnedSlots() {
        val s = Slots.bootScript(listOf(Triple("com.example.app", "p2", 10123), Triple("../bad", "p1", 1)))
        assertTrue(s.contains("mount --bind"))
        assertTrue(s.contains("sys.boot_completed"))
        assertFalse(s.contains("../bad"))
    }

    @Test fun unbindOnlyTouchesThatApp() {
        val s = Slots.unbindScript("com.example.app")
        assertTrue(s.contains("umount -l '/data/user/0/com.example.app'"))
        assertFalse(s.contains("com.other.app"))
    }
}
