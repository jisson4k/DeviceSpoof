package com.devicespoof.module

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mirage 6.0.0, item F: the sha256 manifest of a backup and the restore check. */
class BackupManifestTest {
    private val a = Backup.Part("./tiktok/p1/data.tar", "a".repeat(64), 100)
    private val b = Backup.Part("./tiktok/p1/de.tar", "b".repeat(64), 200)

    @Test fun manifestListsEveryPartWithItsHash() {
        val json = JSONObject(Backup.manifestJson("tiktok-ABC-123-456", listOf(a, b), 1234L))
        assertEquals(2, json.getJSONArray("files").length())
        assertEquals("tiktok-ABC-123-456", json.getString("name"))
        assertEquals(1234L, json.getLong("created"))
        assertTrue(json.getString("keystore").isNotEmpty())
    }

    @Test fun goodHashesPass() {
        val json = JSONObject(Backup.manifestJson("x", listOf(a, b)))
        val actual = mapOf("./tiktok/p1/data.tar" to "a".repeat(64), "./tiktok/p1/de.tar" to "B".repeat(64))
        assertEquals(emptyList<String>(), Backup.brokenParts(json, actual))
    }

    @Test fun aChangedOrMissingPartIsReported() {
        val json = JSONObject(Backup.manifestJson("x", listOf(a, b)))
        val actual = mapOf("./tiktok/p1/data.tar" to "c".repeat(64))
        val broken = Backup.brokenParts(json, actual)
        assertEquals(2, broken.size)
        assertTrue(broken.contains("./tiktok/p1/data.tar"))
        assertTrue(broken.contains("./tiktok/p1/de.tar"))
    }

    @Test fun anEmptyManifestBreaksNothing() {
        assertEquals(emptyList<String>(), Backup.brokenParts(JSONObject(), emptyMap()))
    }
}
