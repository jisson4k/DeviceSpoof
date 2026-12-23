package com.devicespoof.module

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 6.1.2 bug 1: the Google tile must show the official 4-color G, and the tile must not tint it.
 * Reads the shipped resources from the module directory (the unit-test working directory is app/).
 */
class GoogleLogoTest {
    private fun drawable(name: String) = File("src/main/res/drawable/$name").readText()

    @Test fun googleDrawableHasFourSegmentColors() {
        for (name in listOf("ic_brand_google.xml", "logo_google.xml")) {
            val xml = drawable(name)
            val colors = Regex("#([0-9A-Fa-f]{6,8})").findAll(xml)
                .map { it.groupValues[1].uppercase().takeLast(6) }.toSet()
            assertEquals("$name must have exactly 4 fill colors, got $colors", 4, colors.size)
            assertTrue("$name blue", "4285F4" in colors)
            assertTrue("$name red", "EA4335" in colors)
            assertTrue("$name yellow", "FBBC05" in colors)
            assertTrue("$name green", "34A853" in colors)
            // each segment is its own path
            assertEquals("$name path count", 4, Regex("<path").findAll(xml).count())
        }
    }

    @Test fun tileDoesNotTintTheGoogleLogo() {
        val kt = File("src/main/java/com/devicespoof/module/ui/components/BrandLogoTile.kt").readText()
        assertFalse("Google must not be tinted", kt.contains("ColorFilter.tint"))
        assertFalse(kt.contains("slug == \"google\") ColorFilter"))
    }

    @Test fun logoGeneratorSkipsGoogle() {
        val sh = File("../tools/gen_logos.sh").readText()
        val loop = sh.lineSequence().first { it.startsWith("for s in ") }
        assertFalse("gen_logos.sh must not fetch google.svg", loop.contains(" google "))
        assertTrue("the shipped file stays protected", drawable("ic_brand_google.xml").isNotEmpty())
    }

    @Test fun keepRulesProtectBothNames() {
        val keep = File("src/main/res/raw/keep.xml").readText()
        assertTrue(keep.contains("@drawable/logo_*"))
        assertTrue(keep.contains("@drawable/ic_brand_*"))
    }
}
