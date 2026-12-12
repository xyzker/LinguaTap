package com.kienhoang.linguatap.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlToolsTest {
    @Test
    fun hostsGetHttps() {
        assertEquals("https://example.com", normalizeAddress("example.com"))
        assertEquals("https://example.com/path?q=1", normalizeAddress("example.com/path?q=1"))
        assertEquals("https://localhost:8080/x", normalizeAddress("localhost:8080/x"))
        assertEquals("https://192.168.1.5:8080", normalizeAddress("192.168.1.5:8080"))
    }

    @Test
    fun wordsAndNonWebSchemesBecomeSearches() {
        assertEquals(searchUrl("hello world"), normalizeAddress("hello world"))
        assertEquals(searchUrl("node.js"), normalizeAddress("node.js"))
        assertEquals(searchUrl("mailto:me@example.com"), normalizeAddress("mailto:me@example.com"))
        assertEquals(searchUrl("javascript:alert(1)"), normalizeAddress("javascript:alert(1)"))
    }

    @Test
    fun explicitHttpIsKept() {
        assertEquals("https://example.com/a", normalizeAddress("https://example.com/a"))
        assertEquals("http://example.com/", normalizeAddress("http://example.com/"))
    }

    @Test
    fun homeIsBlankInTheAddressBar() {
        assertEquals("", displayAddress(HOME_URL))
        assertTrue(isHomeUrl(HOME_URL))
        assertFalse(isIncomingWebUrl("javascript:alert(1)"))
        assertTrue(isIncomingWebUrl("https://example.com"))
    }

    @Test
    fun searchEncodesSpaces() {
        assertTrue(searchUrl("hello world").contains("hello+world"))
    }
}
