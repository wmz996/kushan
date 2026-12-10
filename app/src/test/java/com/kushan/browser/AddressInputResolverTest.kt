package com.kushan.browser

import com.kushan.browser.navigation.AddressInputResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AddressInputResolverTest {

    @Test
    fun emptyInputReturnsNoTarget() {
        val resolver = AddressInputResolver({ "google" }, { it })
        assertNull(resolver.resolve("   "))
    }

    @Test
    fun trimsAndPreservesExplicitSchemeUrls() {
        val resolver = AddressInputResolver({ "google" }, { it })
        assertEquals("https://example.com/path", resolver.resolve("  https://example.com/path  "))
        assertEquals("custom+scheme://host/value", resolver.resolve("custom+scheme://host/value"))
    }

    @Test
    fun recognizesDomainsLocalhostAndIpAddressesAsUrlTargets() {
        val resolver = AddressInputResolver({ "google" }, { it })
        assertEquals("example.com", resolver.resolve("example.com"))
        assertEquals("sub.example.co.uk/path", resolver.resolve("sub.example.co.uk/path"))
        assertEquals("localhost:8080/path", resolver.resolve("localhost:8080/path"))
        assertEquals("127.0.0.1:3000", resolver.resolve("127.0.0.1:3000"))
        assertTrue(resolver.looksLikeUrl("LOCALHOST"))
    }

    @Test
    fun searchTermsUseTheSelectedSearchEngineAndEncoder() {
        val encoder: (String) -> String = { it.replace(" ", "%20") }

        assertEquals(
            "https://www.baidu.com/s?wd=two%20words",
            AddressInputResolver({ "baidu" }, encoder).resolve("two words")
        )
        assertEquals(
            "https://www.google.com/search?q=two%20words",
            AddressInputResolver({ "google" }, encoder).resolve("two words")
        )
        assertEquals(
            "https://duckduckgo.com/?q=two%20words",
            AddressInputResolver({ "ddg" }, encoder).resolve("two words")
        )
        assertEquals(
            "https://www.bing.com/search?q=two%20words",
            AddressInputResolver({ "unknown" }, encoder).resolve("two words")
        )
    }
}
