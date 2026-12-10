package com.kushan.browser

import com.kushan.browser.privacy.SiteOriginPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SiteOriginPolicyTest {

    @Test
    fun normalizesHttpsOriginAndPort() {
        assertEquals(
            "https://ai.example:8443",
            SiteOriginPolicy.normalizeSecureOrigin("HTTPS://AI.EXAMPLE:8443/")
        )
    }

    @Test
    fun allowsPlainHttpOnlyForLoopbackDevelopmentHosts() {
        assertEquals(
            "http://localhost:8080",
            SiteOriginPolicy.normalizeSecureOrigin("http://localhost:8080/")
        )
        assertEquals(
            "http://127.0.0.1:3000",
            SiteOriginPolicy.normalizeSecureOrigin("http://127.0.0.1:3000/")
        )
        assertNull(SiteOriginPolicy.normalizeSecureOrigin("http://ai.example/"))
    }

    @Test
    fun rejectsCredentialsPathsQueriesAndFragments() {
        listOf(
            "https://user:pass@ai.example/",
            "https://ai.example/private",
            "https://ai.example/?x=1",
            "https://ai.example/#section"
        ).forEach { origin ->
            assertNull(SiteOriginPolicy.normalizeSecureOrigin(origin))
        }
    }
}
