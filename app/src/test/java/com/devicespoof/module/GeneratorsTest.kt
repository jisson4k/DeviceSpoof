package com.devicespoof.module

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneratorsTest {

    private fun luhnOk(s: String): Boolean {
        var sum = 0
        var dbl = false
        for (i in s.length - 1 downTo 0) {
            var d = s[i] - '0'
            if (dbl) { d *= 2; if (d > 9) d -= 9 }
            sum += d
            dbl = !dbl
        }
        return sum % 10 == 0
    }

    @Test fun imsiMatchesOperator() {
        repeat(50) {
            val imsi = Rand.imsi("60503")
            assertEquals(15, imsi.length)
            assertTrue(imsi.startsWith("60503"))
            val us = Rand.imsi("310260")
            assertEquals(15, us.length)
            assertTrue(us.startsWith("310260"))
        }
    }

    @Test fun iccidUsesCountryPrefixAndLuhn() {
        repeat(50) {
            val tn = Rand.iccid("216", "03")
            assertTrue(tn, tn.startsWith("8921603"))
            assertEquals(19, tn.length)
            assertTrue(luhnOk(tn))
            val us = Rand.iccid("1", "260")
            assertTrue(us.startsWith("89160"))
            assertTrue(luhnOk(us))
        }
    }

    @Test fun imeiLuhnAndTac() {
        repeat(50) {
            val a = Gen.imeiFor("Apple")
            assertEquals(15, a.length)
            assertTrue(a.startsWith("35"))
            assertTrue(luhnOk(a))
            assertTrue(luhnOk(Rand.imei()))
        }
    }

    @Test fun phoneIsE164() {
        val dz = Presets.byIso("dz")!!
        repeat(20) {
            val n = Rand.phone(dz)
            assertTrue(n, n.startsWith("+213"))
            assertFalse(n, n.startsWith("+2130"))
        }
    }

    @Test fun tunisiaOperatorsFixed() {
        val tn = Presets.byIso("tn")!!
        assertEquals("60503", tn.simOperator)
        assertTrue(tn.operators.any { it.first == "60502" && it.second == "Tunisie Telecom" })
    }

    @Test fun buildFieldsGenerated() {
        val p = ModelPreset(
            name = "Galaxy S25 Ultra", brand = "samsung", manufacturer = "samsung", model = "SM-S938B",
            device = "pa3q", product = "pa3qxxx", board = "", hardware = "", display = "", buildId = "BP4A.251205.006",
            bootloader = "", fingerprint = "samsung/pa3qxxx/pa3q:16/BP4A.251205.006/S938BXXUACZF1:user/release-keys"
        )
        val c = Gen.complete(p)
        assertEquals("sun", c.board)
        assertEquals("qcom", c.hardware)
        assertEquals("BP4A.251205.006.S938BXXUACZF1", c.display)
        assertEquals("S938BXXUACZF1", c.bootloader)
        assertEquals("16", c.release)
        assertEquals("Galaxy S25 Ultra", c.deviceName)
    }

    @Test fun userAgentPatched() {
        val real = "Mozilla/5.0 (Linux; Android 14; moto g54 5G Build/U1TDS34.94-12-9; wv) AppleWebKit/537.36"
        val ua = Gen.patchUserAgent(real, "16", "SM-S938B")
        assertTrue(ua, ua.contains("(Linux; Android 16; SM-S938B)"))
        assertFalse(ua.contains("moto"))
    }

    @Test fun cellFieldsInRange() {
        repeat(20) {
            val f = Gen.cellFields()
            assertTrue(f["cell_tac"]!!.toInt() in 1..65535)
            assertTrue(f["cell_pci"]!!.toInt() in 0..503)
            assertTrue(f["cell_ci"]!!.toLong() in 0..0x0FFFFFFF)
        }
    }
}
