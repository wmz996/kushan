package com.kushan.browser.privacy

import android.webkit.GeolocationPermissions

object SiteGeolocationPermissionPolicy {
    const val PERMISSION_COARSE_LOCATION = "android.permission.ACCESS_COARSE_LOCATION"
    const val PERMISSION_FINE_LOCATION = "android.permission.ACCESS_FINE_LOCATION"

    fun hasAnyLocationPermission(grantedPermissions: Set<String>): Boolean =
        PERMISSION_COARSE_LOCATION in grantedPermissions ||
            PERMISSION_FINE_LOCATION in grantedPermissions

    fun permissionsToRequest(alreadyGranted: Set<String>): Array<String> =
        if (hasAnyLocationPermission(alreadyGranted)) {
            emptyArray()
        } else {
            arrayOf(PERMISSION_COARSE_LOCATION, PERMISSION_FINE_LOCATION)
        }
}

/** Keeps location consent separate from the operating-system permission state. */
class SiteGeolocationPermissionCoordinator {
    data class Prompt(
        val origin: String,
        val androidPermissionsToRequest: Array<String>
    )

    private data class Pending(
        val tabId: Int,
        val originalOrigin: String,
        val callback: GeolocationPermissions.Callback,
        val alreadyGrantedPermissions: Set<String>
    )

    private var pending: Pending? = null

    val hasPending: Boolean
        get() = pending != null

    fun begin(
        tabId: Int,
        origin: String,
        callback: GeolocationPermissions.Callback,
        hasAndroidPermission: (String) -> Boolean
    ): Prompt? {
        if (pending != null) {
            runCatching { callback.invoke(origin, false, false) }
            return null
        }

        val normalizedOrigin = SiteOriginPolicy.normalizeSecureOrigin(origin) ?: run {
            runCatching { callback.invoke(origin, false, false) }
            return null
        }

        val requestedPermissions = setOf(
            SiteGeolocationPermissionPolicy.PERMISSION_COARSE_LOCATION,
            SiteGeolocationPermissionPolicy.PERMISSION_FINE_LOCATION
        )
        val granted = requestedPermissions.filterTo(linkedSetOf(), hasAndroidPermission)
        pending = Pending(tabId, origin, callback, granted)

        return Prompt(
            origin = normalizedOrigin,
            androidPermissionsToRequest =
                SiteGeolocationPermissionPolicy.permissionsToRequest(granted)
        )
    }

    /** A website origin permission is never retained across requests or app restarts. */
    fun complete(androidGrantedPermissions: Set<String>) {
        val active = pending ?: return
        pending = null
        val hasLocation = SiteGeolocationPermissionPolicy.hasAnyLocationPermission(
            active.alreadyGrantedPermissions + androidGrantedPermissions
        )
        runCatching { active.callback.invoke(active.originalOrigin, hasLocation, false) }
    }

    fun deny() {
        val active = pending ?: return
        pending = null
        runCatching { active.callback.invoke(active.originalOrigin, false, false) }
    }

    fun cancel(tabId: Int, origin: String?) {
        val active = pending ?: return
        if (active.tabId != tabId) return
        if (!origin.isNullOrBlank() &&
            SiteOriginPolicy.normalizeSecureOrigin(origin) !=
                SiteOriginPolicy.normalizeSecureOrigin(active.originalOrigin)
        ) {
            return
        }
        deny()
    }

    fun cancelForTab(tabId: Int) {
        if (pending?.tabId == tabId) deny()
    }
}
