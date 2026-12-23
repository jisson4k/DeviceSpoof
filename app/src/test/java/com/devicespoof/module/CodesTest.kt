package com.devicespoof.module

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mirage 6.0.0, item G: short codes, full names, never reused. */
class CodesTest {
    @Test fun phoneCodesAreThreeChars() {
        val a = Codes.newPhoneCode(emptySet())
        assertEquals("AAA", a)
        assertEquals(3, a.length)
        val b = Codes.newPhoneCode(setOf("AAA"))
        assertEquals("AAB", b)
    }

    @Test fun phoneCodesFallToDigitMiddleWhenLettersRunOut() {
        val all = HashSet<String>()
        for (a in 'A'..'Z') for (b in 'A'..'Z') for (c in 'A'..'Z') all.add("$a$b$c")
        val next = Codes.newPhoneCode(all)
        assertEquals("A0A", next)
        assertEquals(3, next.length)
    }

    @Test fun numbersAreThreeDigitsAndNeverReused() {
        assertEquals("100", Codes.newNumber(emptySet()))
        assertEquals("101", Codes.newNumber(setOf("100")))
        assertEquals(3, Codes.newNumber(setOf("100", "101", "102")).length)
        assertNotEquals("100", Codes.newNumber(setOf("100")))
    }

    @Test fun fullNameMatchesTheSpecExample() {
        assertEquals("tiktok-abc-123-456".uppercase(), Codes.fullName("TikTok", "abc", "123", "456").uppercase())
        assertEquals("tiktok-ABC-123-456", Codes.fullName("TikTok", "abc", "123", "456"))
    }

    @Test fun slugKeepsLettersAndDigits() {
        assertEquals("telegramx", Codes.slug("Telegram X"))
        assertEquals("app", Codes.slug("!!!"))
        assertTrue(Codes.slug("x".repeat(50)).length <= 20)
    }

    @Test fun shortLabelKeepsTheCodesVisible() {
        val long = "verylongapplicationname-ABC-123-456"
        val s = Codes.shortLabel(long, 24)
        assertTrue(s.length <= 24)
        assertTrue(s.endsWith("ABC-123-456"))
        assertEquals("a-ABC-123-456", Codes.shortLabel("a-ABC-123-456", 40))
    }

    @Test fun usedCodesAreNeverHandedOutAgain() {
        val used = setOf("AAA", "123", "456")
        assertFalse(Codes.newPhoneCode(used) in used)
        assertFalse(Codes.newNumber(used) in used)
    }
}
