package com.devicespoof.module

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 6.1.2 bug 3: the offline map must always resize itself, redraw on size change, report JS errors, and
 * cover at least 100 land polygons. The emulator test checks the live WebView; this checks the asset.
 */
class MapAssetTest {
    private val html = File("src/main/assets/map.html").readText()
    private val data = File("src/main/assets/worldmap.js").readText()

    @Test fun landDataIsLoadedFromTheAssetFolder() {
        assertTrue("page loads the land data", html.contains("<script src=\"worldmap.js\">"))
        assertTrue("data defines WORLD", data.contains("window.WORLD="))
        // rings are separated by "]],[[": one polygon each
        val polys = Regex("\\]\\],\\[\\[").findAll(data).count() + 1
        assertTrue("land polygons ($polys) must be over 100", polys > 100)
    }

    @Test fun mapSizesItsCanvasFromTheLayout() {
        assertTrue("ResizeObserver", html.contains("new ResizeObserver"))
        assertTrue("redraw callable from Android", html.contains("window.redraw"))
        assertTrue("no draw into a 0 canvas", html.contains("if (w < 1 || h < 1) return"))
        assertTrue("fit world after layout", html.contains("window.fitWorld"))
        assertTrue("ocean colour is visible", html.contains("#12202E"))
        assertTrue("land colour", html.contains("#3E5068"))
    }

    @Test fun errorsAreReportedAndNeverBlank() {
        assertTrue("window.onerror", html.contains("window.onerror"))
        assertTrue("stats bridge", html.contains("AndroidBridge.onStats"))
        assertTrue("stats json", html.contains("window.mapStats"))
        assertTrue("ocean is painted first", html.contains("ctx.fillRect(0, 0, W, H)"))
        assertFalse("no network tiles", html.contains("https://tile"))
    }

    @Test fun tapStillPicksAPoint() {
        assertTrue(html.contains("function setMarker"))
        assertTrue(html.contains("AndroidBridge.onPick"))
        assertTrue(html.contains("pointerup"))
    }
}
