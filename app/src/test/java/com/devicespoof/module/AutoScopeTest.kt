package com.devicespoof.module

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoScopeTest {
    private val installed = listOf("com.a", "com.b", "com.google.android.gms", "android", "com.android.phone", SpoofSchema.MODULE_PKG)

    @Test fun onAddsAllButExcludedFixedAndSelf() {
        val p = AutoScope.plan(installed, AutoScope.DEFAULT_EXCLUDE, emptySet(), on = true)
        assertEquals(listOf("com.a", "com.b"), p.add)
        assertTrue(p.remove.isEmpty())
    }

    @Test fun onRemovesNewlyExcludedOnlyIfMirageAddedIt() {
        val p = AutoScope.plan(installed, setOf("com.b"), emptySet(), on = true, addedBefore = setOf("com.a"))
        assertEquals(listOf("com.a", "com.google.android.gms"), p.add)
        assertTrue(p.remove.isEmpty())
        val q = AutoScope.plan(installed, setOf("com.b"), emptySet(), on = true, addedBefore = setOf("com.b"))
        assertEquals(listOf("com.b"), q.remove)
    }

    @Test fun offRemovesOnlyMirageAddedAndKeepsTargets() {
        val p = AutoScope.plan(installed, emptySet(), setOf("com.a"), on = false, addedBefore = setOf("com.a", "com.b", "android"))
        assertTrue(p.add.isEmpty())
        assertEquals(listOf("com.b"), p.remove)
    }

    @Test fun logoSlugs() {
        assertEquals("apple", Logos.slug("Apple iPhone"))
        assertEquals("huawei", Logos.slug("HUAWEI · HONOR"))
        assertEquals("lg", Logos.slug("lge"))
        assertEquals("redmi", Logos.slug("Redmi", "Xiaomi"))
    }
}
