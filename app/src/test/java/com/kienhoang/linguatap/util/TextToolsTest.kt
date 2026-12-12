package com.kienhoang.linguatap.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextToolsTest {
    @Test
    fun lookupTextIsCleanAndBounded() {
        assertEquals("Serendipity", cleanLookupText("  “Serendipity,”  "))
        assertEquals("give up", cleanLookupText("give   up"))
        assertEquals(MAX_LOOKUP_CHARS, cleanLookupText("x".repeat(200)).length)
    }

    @Test
    fun vocabularyIdIgnoresCaseAndSpacing() {
        assertEquals("en:give up", vocabularyId("  Give   Up "))
        assertTrue(isPhrase("give up"))
        assertFalse(isPhrase("word"))
    }

    @Test
    fun pageFieldsAreSanitised() {
        assertEquals("A title", cleanPageTitle("  A\n\ntitle  "))
        assertEquals("A sentence here.", cleanPageSentence(" A   sentence\nhere. "))
        assertNull(cleanPageTitle("   "))
        assertNull(cleanPageSentence(null))
        assertEquals("example.com", hostOf("https://www.example.com/a"))
        assertNull(hostOf("not a url"))
    }
}
