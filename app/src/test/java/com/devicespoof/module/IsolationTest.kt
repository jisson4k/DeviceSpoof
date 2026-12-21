package com.devicespoof.module

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class IsolationTest {
    @Test fun lockedArchiveRoundTrips() {
        val data = ByteArray(200_000) { (it * 31 % 251).toByte() }
        val enc = ByteArrayOutputStream()
        Backup.encrypt(ByteArrayInputStream(data), enc, "s3cret".toCharArray())
        val dec = ByteArrayOutputStream()
        assertTrue(Backup.decrypt(ByteArrayInputStream(enc.toByteArray()), dec, "s3cret".toCharArray()))
        assertArrayEquals(data, dec.toByteArray())
    }

    @Test fun wrongPasswordIsRefused() {
        val enc = ByteArrayOutputStream()
        Backup.encrypt(ByteArrayInputStream("hello".toByteArray()), enc, "a".toCharArray())
        assertFalse(Backup.decrypt(ByteArrayInputStream(enc.toByteArray()), ByteArrayOutputStream(), "b".toCharArray()))
        assertFalse(Backup.decrypt(ByteArrayInputStream("junk".toByteArray()), ByteArrayOutputStream(), "a".toCharArray()))
    }

    @Test fun launcherTapGoesBackToMain() {
        assertEquals("p0", Profiles.routeFor("p2", viaMirage = false, isLauncherTap = true))
        assertNull(Profiles.routeFor("p2", viaMirage = true, isLauncherTap = true))
        assertNull(Profiles.routeFor("p0", viaMirage = false, isLauncherTap = true))
        assertNull(Profiles.routeFor(null, viaMirage = false, isLauncherTap = true))
        assertNull(Profiles.routeFor("p2", viaMirage = false, isLauncherTap = false))
    }
}
