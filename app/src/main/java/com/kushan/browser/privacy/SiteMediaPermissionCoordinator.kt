package com.kushan.browser.privacy

import android.webkit.PermissionRequest

/** Coordinates one outstanding WebView media permission prompt at a time. */
class SiteMediaPermissionCoordinator {
    data class Prompt(
        val origin: String,
        val labels: List<String>,
        val androidPermissionsToRequest: Array<String>
    )

    private data class Pending(
        val tabId: Int,
        val request: PermissionRequest,
        val plan: SiteMediaPermissionPlan,
        val alreadyGrantedPermissions: Set<String>
    )

    private var pending: Pending? = null

    val hasPending: Boolean get() = pending != null

    fun begin(
        tabId: Int,
        request: PermissionRequest,
        hasAndroidPermission: (String) -> Boolean
    ): Prompt? {
        if (pending != null) {
            runCatching { request.deny() }
            return null
        }
        val plan = SiteMediaPermissionPolicy.createPlan(
            request.origin.toString(),
            request.resources.toList()
        ) ?: run {
            runCatching { request.deny() }
            return null
        }

        val alreadyGranted = plan.androidPermissions.filterTo(linkedSetOf(), hasAndroidPermission)
        pending = Pending(tabId, request, plan, alreadyGranted)
        return Prompt(
            origin = plan.origin,
            labels = plan.labels,
            androidPermissionsToRequest = plan.androidPermissions
                .filterNot { it in alreadyGranted }
                .toTypedArray()
        )
    }

    /** Grant only resources whose matching Android runtime permission is available. */
    fun complete(androidGrantedPermissions: Set<String>) {
        val active = pending ?: return
        pending = null
        val grantedPermissions = active.alreadyGrantedPermissions + androidGrantedPermissions
        val resources = active.plan.permissionByResource
            .filterValues { it in grantedPermissions }
            .keys
            .toTypedArray()

        runCatching {
            if (resources.isEmpty()) active.request.deny()
            else active.request.grant(resources)
        }
    }

    fun deny() {
        denyPending()
    }

    fun cancel(request: PermissionRequest) {
        val active = pending ?: return
        if (active.request === request) {
            pending = null
            runCatching { request.deny() }
        }
    }

    fun cancelForTab(tabId: Int) {
        val active = pending ?: return
        if (active.tabId == tabId) {
            pending = null
            runCatching { active.request.deny() }
        }
    }

    private fun denyPending() {
        val active = pending ?: return
        pending = null
        runCatching { active.request.deny() }
    }
}
