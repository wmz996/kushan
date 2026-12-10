package com.kushan.browser

import com.kushan.browser.privacy.SiteGeolocationPermissionPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SiteGeolocationPermissionPolicyTest {

    @Test
    fun eitherApproximateOrPrecisePermissionIsSufficient() {
        assertTrue(
            SiteGeolocationPermissionPolicy.hasAnyLocationPermission(
                setOf(SiteGeolocationPermissionPolicy.PERMISSION_COARSE_LOCATION)
            )
        )
        assertTrue(
            SiteGeolocationPermissionPolicy.hasAnyLocationPermission(
                setOf(SiteGeolocationPermissionPolicy.PERMISSION_FINE_LOCATION)
            )
        )
        assertFalse(SiteGeolocationPermissionPolicy.hasAnyLocationPermission(emptySet()))
    }

    @Test
    fun existingLocationPermissionAvoidsRequestingMorePrecision() {
        assertTrue(
            SiteGeolocationPermissionPolicy.permissionsToRequest(
                setOf(SiteGeolocationPermissionPolicy.PERMISSION_COARSE_LOCATION)
            ).isEmpty()
        )
        assertTrue(
            SiteGeolocationPermissionPolicy.permissionsToRequest(emptySet()).toSet().containsAll(
                listOf(
                    SiteGeolocationPermissionPolicy.PERMISSION_COARSE_LOCATION,
                    SiteGeolocationPermissionPolicy.PERMISSION_FINE_LOCATION
                )
            )
        )
    }
}
