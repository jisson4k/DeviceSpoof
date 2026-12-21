package com.devicespoof.module

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemWideTest {

    @Test fun sim2TowersUseOwnKeys() {
        val f = Gen.cellFields(2)
        assertEquals(setOf("cell2_tac", "cell2_ci", "cell2_pci", "cell2_earfcn"), f.keys)
        assertTrue(f["cell2_pci"]!!.toInt() in 0..503)
        assertEquals(setOf("cell_tac", "cell_ci", "cell_pci", "cell_earfcn"), Gen.cellFields(1).keys)
    }

    @Test fun schemaHasTowersForBothSims() {
        val keys = SpoofSchema.fields.map { it.key }
        for (k in listOf("cell_tac", "cell2_tac", "cell2_ci", "cell2_pci", "cell2_earfcn")) assertTrue(k, k in keys)
        assertTrue(SpoofSchema.G_CELL2 in SpoofSchema.groups)
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test fun towerSlotFromRealCarrier() {
        // SIM 1 Mobilis (60301), SIM 2 eSIM Ooredoo (60303) on logical slot 1
        val real = listOf(0 to setOf("60301"), 1 to setOf("60303"))
        assertEquals(0, Gen.slotForPlmn("60301", real))
        assertEquals(1, Gen.slotForPlmn("60303", real))
        assertEquals(-1, Gen.slotForPlmn("60302", real))
        assertEquals(-1, Gen.slotForPlmn(null, real))
        // both SIMs on one carrier: ambiguous
        assertEquals(-1, Gen.slotForPlmn("60301", listOf(0 to setOf("60301"), 1 to setOf("60301"))))
    }

    @Test fun rootPropsSkipHardwareAndVersion() {
        val p = RootProps.propsFor(mapOf(
            "brand" to "google", "manufacturer" to "Google", "model" to "Pixel 11 Pro",
            "device" to "grizzly", "product" to "grizzly", "board" to "grizzly", "hardware" to "grizzly",
            "fingerprint" to "google/grizzly/grizzly:17/CP1A.260305.018/1:user/release-keys",
            "serial" to "ABC123", "device_name" to "Pixel 11 Pro"
        ))
        assertEquals("Pixel 11 Pro", p["ro.product.model"])
        assertEquals("Pixel 11 Pro", p["ro.product.vendor.model"])
        assertEquals("grizzly", p["ro.product.name"])
        assertEquals("ABC123", p["ro.serialno"])
        assertTrue(p.containsKey("ro.build.fingerprint"))
        for (k in p.keys) {
            assertFalse(k, k.startsWith("ro.hardware") || k.startsWith("ro.board") || k.contains("build.version") ||
                k == "ro.product.board" || k.startsWith("ro.vendor.build"))
        }
        assertTrue(RootProps.propsFor(emptyMap()).isEmpty())
    }

    @Test fun rootScriptIsSelfContained() {
        val sc = RootProps.installScript(linkedMapOf("ro.product.model" to "Pixel 11 Pro"), "2.1.0")
        assertTrue(sc.contains("${RootProps.MOD_DIR}/post-fs-data.sh"))
        assertTrue(sc.contains("ro.product.model=Pixel 11 Pro"))
        assertTrue(sc.contains("resetprop"))
        assertTrue(sc.contains("booting"))
        assertTrue(sc.contains("sys.boot_completed"))
        assertTrue(sc.trim().endsWith("echo MIRAGE_OK"))
        // heredocs are quoted so the shell never expands the values
        assertTrue(sc.contains("<<'MIRAGE_EOF'"))
        assertFalse(sc.contains("\${'$'}"))
    }

    @Test fun eidLooksReal() {
        repeat(200) {
            val e = Rand.eid()
            assertEquals(32, e.length)
            assertTrue(e.all { it.isDigit() })
            assertTrue(e.startsWith("89"))
            assertEquals(1, java.math.BigInteger(e).mod(java.math.BigInteger.valueOf(97)).toInt())
        }
        assertTrue(SpoofSchema.fields.any { it.key == "eid" && it.group == SpoofSchema.G_SIM2 })
    }

    @Test fun androidModelGetsUserAgent() {
        val p = ModelPreset(name = "Pixel 10 Pro", brand = "google", manufacturer = "Google", model = "Pixel 10 Pro",
            device = "blazer", product = "blazer", board = "", hardware = "", display = "", buildId = "BD1A",
            bootloader = "", fingerprint = "google/blazer/blazer:16/BD1A/1:user/release-keys")
        val ua = p.toMap()["user_agent"]!!
        assertTrue(ua, ua.contains("Android 16; Pixel 10 Pro)"))
        assertTrue(ua.startsWith("Mozilla/5.0 (Linux;"))
    }

    @Test fun flagsFromIso() {
        assertEquals("\uD83C\uDDE9\uD83C\uDDFF", flagEmoji("dz"))
        assertEquals("\uD83C\uDDFA\uD83C\uDDF8", flagEmoji("US"))
    }

    @Test fun everyModelHasHardwareFingerprint() {
        val f = listOf(java.io.File("src/main/assets/models.json"), java.io.File("app/src/main/assets/models.json")).first { it.exists() }
        val root = org.json.JSONObject(f.readText())
        val brands = root.getJSONArray("brands")
        var n = 0
        for (i in 0 until brands.length()) {
            val ms = brands.getJSONObject(i).getJSONArray("models")
            for (j in 0 until ms.length()) {
                val m = ms.getJSONObject(j)
                for (k in listOf("socModel", "gpu", "screen", "density", "ramGb", "cores")) assertTrue(m.optString("name") + " " + k, m.optString(k).isNotEmpty())
                assertTrue(Regex("\\d+x\\d+").matches(m.getString("screen")))
                n++
            }
        }
        assertTrue(n > 150)
    }

    @Test fun rootLiveScriptsSaveAndRestore() {
        val a = RootProps.liveApplyScript(linkedMapOf("ro.product.model" to "Pixel 11 Pro", "ro.x" to "it's"))
        assertTrue(a.contains("orig.conf"))
        assertTrue(a.contains("-n 'ro.product.model' 'Pixel 11 Pro'"))
        assertTrue(a.contains("'it'\\''s'"))
        val r = RootProps.liveRestoreScript()
        assertTrue(r.contains("orig.conf") && r.contains("rm -rf ${RootProps.MOD_DIR}"))
        assertTrue(RootProps.propsFor(mapOf("soc_model" to "SM8750"))["ro.soc.model"] == "SM8750")
    }
}
