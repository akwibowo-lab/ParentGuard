package id.parentguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebFilterManagerTest {

    @Test
    fun normalizeDomains_stripsSchemePathAndDeduplicates() {
        val raw = listOf(
            "https://Example.COM/path?q=1",
            "http://example.com/",
            "*.Sub.Domain.org",
            "invalid",
            "   "
        )
        val result = WebFilterManager.normalizeDomains(raw)
        assertEquals(listOf("example.com", "sub.domain.org"), result)
    }

    @Test
    fun buildChromePolicyPayload_blockMode() {
        val config = WebFilterConfig(
            mode = WebFilterConfig.MODE_BLOCK,
            domains = listOf("tiktok.com", "https://instagram.com/explore"),
            disableIncognito = true,
            disableDoh = true,
            forceSafeSearch = true
        )
        val payload = WebFilterManager.buildChromePolicyPayload(config)
        assertEquals(listOf("tiktok.com", "instagram.com"), payload.urlBlocklist)
        assertTrue(payload.urlAllowlist.isEmpty())
        assertEquals(1, payload.incognitoModeAvailability)
        assertEquals("off", payload.dnsOverHttpsMode)
        assertEquals(true, payload.forceGoogleSafeSearch)
    }

    @Test
    fun buildChromePolicyPayload_whitelistModeBlocksAllExceptAllowed() {
        val config = WebFilterConfig(
            mode = WebFilterConfig.MODE_ALLOW,
            domains = listOf("kemdikbud.go.id", "classroom.google.com"),
            disableIncognito = true,
            disableDoh = true,
            forceSafeSearch = false
        )
        val payload = WebFilterManager.buildChromePolicyPayload(config)
        assertEquals(listOf("*"), payload.urlBlocklist)
        assertEquals(listOf("kemdikbud.go.id", "classroom.google.com"), payload.urlAllowlist)
        assertEquals(1, payload.incognitoModeAvailability)
        assertEquals("off", payload.dnsOverHttpsMode)
        assertNull(payload.forceGoogleSafeSearch)
    }

    @Test
    fun buildChromePolicyPayload_offModeClearsPolicies() {
        val config = WebFilterConfig(
            mode = WebFilterConfig.MODE_OFF,
            domains = listOf("example.com"),
            disableIncognito = true,
            disableDoh = true,
            forceSafeSearch = true
        )
        val payload = WebFilterManager.buildChromePolicyPayload(config)
        assertTrue(payload.urlBlocklist.isEmpty())
        assertTrue(payload.urlAllowlist.isEmpty())
        assertNull(payload.incognitoModeAvailability)
        assertNull(payload.dnsOverHttpsMode)
        assertNull(payload.forceGoogleSafeSearch)
    }
}
