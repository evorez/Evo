package com.evo.evorez

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkSanitizerTest {

    @Test
    fun removesUtmAndClickIdsButKeepsFunctionalParams() {
        val r = LinkSanitizer.clean(
            "https://Example.com/article?utm_source=nl&utm_medium=email&fbclid=xyz&id=42&page=2#top"
        )
        assertTrue(r.changed)
        assertEquals("https://example.com/article?id=42&page=2#top", r.cleaned)
        assertEquals(listOf("utm_source", "utm_medium", "fbclid"), r.removedParams)
        assertEquals("example.com", r.host)
        assertEquals("example.com", r.displayHost)
        assertFalse(r.isIdnSuspicious)
        assertNull(r.protocolRisk)
    }

    @Test
    fun neverTouchesSignedOAuthPaymentOrResetParams() {
        val signed = "https://pay.example.com/checkout?amount=10&signature=AbC123&expire=1700000000"
        val oauth = "https://auth.example.com/cb?code=SPLASH&state=xyz&redirect_uri=https%3A%2F%2Fapp.example.com"
        val reset = "https://example.com/reset?token=deadbeef&uid=9"

        for (url in listOf(signed, oauth, reset)) {
            val r = LinkSanitizer.clean(url)
            assertFalse("must not change: $url", r.changed)
            assertEquals(url, r.cleaned)
            assertTrue(r.removedParams.isEmpty())
        }
    }

    @Test
    fun stripsOnlyKnownTrackingNamesCaseInsensitively() {
        val r = LinkSanitizer.clean(
            "https://shop.example.com/p?UTM_Campaign=spring&MsclkID=1&srsltid=abc&keep=1"
        )
        assertTrue(r.changed)
        assertEquals("https://shop.example.com/p?keep=1", r.cleaned)
        assertEquals(setOf("UTM_Campaign", "MsclkID", "srsltid"), r.removedParams.toSet())
    }

    @Test
    fun preservesParamOrderAndEncodingByteForByte() {
        val r = LinkSanitizer.clean(
            "https://example.com/s?b=%2Fhello&a=1&utm_source=x&c=a%26b%3D2&d=1"
        )
        assertEquals("https://example.com/s?b=%2Fhello&a=1&c=a%26b%3D2&d=1", r.cleaned)
    }

    @Test
    fun normalizesSchemeHostAndDefaultPortOnly() {
        val r = LinkSanitizer.clean("HTTPS://WWW.Example.COM:443/path?q=1")
        assertEquals("https://www.example.com/path?q=1", r.cleaned)
        // Non-default port preserved.
        val r2 = LinkSanitizer.clean("https://example.com:8443/x")
        assertEquals("https://example.com:8443/x", r2.cleaned)
        // http default port dropped too.
        val r3 = LinkSanitizer.clean("http://example.com:80/x")
        assertEquals("http://example.com/x", r3.cleaned)
        assertTrue(r3.isHttp)
        assertEquals("http", r3.protocolRisk)
    }

    @Test
    fun emptyQueryAfterCleaningDropsQuestionMark() {
        val r = LinkSanitizer.clean("https://example.com/page?utm_source=x")
        assertEquals("https://example.com/page", r.cleaned)
    }

    @Test
    fun fragmentIsPreservedEvenWhenTrackingParamsRemoved() {
        val r = LinkSanitizer.clean("https://example.com/docs?utm_campaign=q#install")
        assertEquals("https://example.com/docs#install", r.cleaned)
    }

    @Test
    fun detectsPunycodeAndUnicodeHosts() {
        val puny = LinkSanitizer.clean("https://xn--e1afmkfd.example/login")
        assertTrue(puny.isIdnSuspicious)
        assertEquals("xn--e1afmkfd.example", puny.host)
        assertTrue(puny.displayHost.any { it.code > 127 })

        val unicode = LinkSanitizer.clean("https://пример.example/x")
        assertTrue(unicode.isIdnSuspicious)

        val plain = LinkSanitizer.clean("https://github.com/login")
        assertFalse(plain.isIdnSuspicious)
    }

    @Test
    fun nonHttpSchemesAreFlaggedAndUntouched() {
        val r = LinkSanitizer.clean("javascript:alert(1)")
        assertFalse(r.changed)
        assertEquals("javascript", r.protocolRisk)
        val mail = LinkSanitizer.clean("mailto:a@b.c")
        assertFalse(mail.changed)
        assertEquals("mailto", mail.protocolRisk)
    }

    @Test
    fun emptyAndWhitespaceInputSafe() {
        val e = LinkSanitizer.clean("")
        assertFalse(e.changed)
        assertEquals("", e.cleaned)
        val w = LinkSanitizer.clean("   ")
        assertFalse(w.changed)
    }

    @Test
    fun resolveLocationFollowsRelativeAndBlocksForeignSchemes() {
        assertEquals(
            "https://example.com/a/b",
            LinkSanitizer.resolveLocation("https://example.com/a/b", "/a/b")
        )
        assertEquals(
            "https://example.com/next",
            LinkSanitizer.resolveLocation("https://example.com/prev", "next")
        )
        assertEquals(
            "https://evil.example/x",
            LinkSanitizer.resolveLocation("https://example.com/", "https://evil.example/x")
        )
        assertNull(LinkSanitizer.resolveLocation("https://example.com/", "javascript:alert(1)"))
        assertNull(LinkSanitizer.resolveLocation("https://example.com/", "data:text/html,x"))
        assertNull(LinkSanitizer.resolveLocation("https://example.com/", "   "))
    }

    @Test
    fun pathOnlyAndHostOnlyUrlsSurvive() {
        val hostOnly = LinkSanitizer.clean("https://example.com")
        assertEquals("https://example.com", hostOnly.cleaned)
        assertFalse(hostOnly.changed)

        val pathOnly = LinkSanitizer.clean("https://example.com/a/b/c")
        assertEquals("https://example.com/a/b/c", pathOnly.cleaned)
        assertFalse(pathOnly.changed)
    }

    @Test
    fun userinfoIsStrippedFromCleanedOutputButHostParsed() {
        val r = LinkSanitizer.clean("https://user:pass@example.com/path?utm_source=x")
        assertEquals("example.com", r.host)
        assertEquals("https://example.com/path", r.cleaned)
        // Credentials never survive into the cleaned URL.
        assertFalse(r.cleaned.contains("user:pass"))
    }
}
