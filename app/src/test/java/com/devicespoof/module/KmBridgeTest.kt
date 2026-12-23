package com.devicespoof.module

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KmBridgeTest {
    private val fields = linkedMapOf(
        "model" to "Pixel 8",
        "serial" to "1A2B3C4D5E",
        "fingerprint" to "google/shiba/shiba:14/UQ1A.240205.004/11268282:user/release-keys"
    )

    @Test fun applyLineMatchesTheContract() {
        val line = KmBridge.controlLine(fields, on = true)
        assertEquals(
            "model=Pixel 8; serial=1A2B3C4D5E; " +
                "fingerprint=google/shiba/shiba:14/UQ1A.240205.004/11268282:user/release-keys; " +
                "osrelease=5.10.240-DragonHeart-mirage; nodename=localhost; ostype=Linux; on",
            line
        )
    }

    @Test fun offIsABareOff() {
        assertEquals("off", KmBridge.controlLine(fields, on = false))
    }

    @Test fun emptyFieldsKeepTheModuleValue() {
        val line = KmBridge.controlLine(mapOf("model" to "Pixel 8", "serial" to "  "), on = true)
        assertFalse(line.contains("serial="))
        assertTrue(line.contains("model=Pixel 8"))
        assertTrue(line.endsWith("; on"))
    }

    @Test fun valuesCannotBreakTheLine() {
        val line = KmBridge.controlLine(mapOf("model" to "Pixel;8\nrogue=1", "serial" to "abc"), on = true)
        assertTrue(line.contains("model=Pixel 8"))
        assertFalse(line.contains("\n"))
        // the injected newline and ';' cannot start a new pair: model, serial,
        // osrelease, nodename, ostype, on
        val pairs = line.split("; ")
        assertEquals(6, pairs.size)
        assertEquals("on", pairs.last())
        assertEquals(1, pairs.count { it.startsWith("model=") })
    }

    @Test fun osreleasePrefixGuard() {
        assertTrue(KmBridge.osreleaseOk("5.10.240-DragonHeart"))
        assertTrue(KmBridge.osreleaseOk("5.10.240-DragonHeart-mirage"))
        assertFalse(KmBridge.osreleaseOk("5.10.240-android13"))
        assertFalse(KmBridge.osreleaseOk("4.14.190-perf+"))
        assertFalse(KmBridge.osreleaseOk(""))

        // a bad or missing value never reaches the node
        val bad = KmBridge.controlLine(mapOf("osrelease" to "4.14.190-perf+"), on = true)
        assertTrue(bad.contains("osrelease=5.10.240-DragonHeart-mirage"))
        assertFalse(bad.contains("4.14.190"))
        val custom = KmBridge.controlLine(mapOf("osrelease" to "5.10.240-DragonHeart-mirage-2"), on = true)
        assertTrue(custom.contains("osrelease=5.10.240-DragonHeart-mirage-2"))
    }

    @Test fun readBackParsesTheNode() {
        val text = """
            state=on
            model=Pixel 8
            serial=1A2B3C4D5E
            fingerprint=google/shiba/shiba:14/UQ1A.240205.004/11268282:user/release-keys
            osrelease=5.10.240-DragonHeart-mirage
            nodename=localhost
            version=#1 SMP PREEMPT
            ostype=Linux
            machine=aarch64
        """.trimIndent()
        val st = KmBridge.parse(text)
        assertTrue(st.present)
        assertTrue(st.enabled)
        assertEquals("Pixel 8", st.model)
        assertEquals("1A2B3C4D5E", st.serial)
        assertEquals("5.10.240-DragonHeart-mirage", st.osrelease)
        assertEquals("localhost", st.nodename)
        assertEquals("Linux", st.ostype)
    }

    @Test fun readBackAcceptsTheOldColonFormatAndOff() {
        val st = KmBridge.parse("enabled: 0\nmodel: Pixel 8\nunknown: x\n")
        assertTrue(st.present)
        assertFalse(st.enabled)
        assertEquals("Pixel 8", st.model)
        assertFalse(KmBridge.parse("off\n").enabled)
        assertFalse(KmBridge.parse(null).present)
    }
}
