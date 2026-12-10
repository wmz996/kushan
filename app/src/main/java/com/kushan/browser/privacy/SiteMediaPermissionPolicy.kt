package com.kushan.browser.privacy

import java.net.URI
import java.util.Locale

data class SiteMediaPermissionPlan(
    val origin: String,
    val permissionByResource: Map<String, String>,
    val labelByResource: Map<String, String>
) {
    val androidPermissions: Set<String>
        get() = permissionByResource.values.toSet()

    val labels: List<String>
        get() = permissionByResource.keys.mapNotNull(labelByResource::get)
}

/**
 * Allows only camera and microphone requests from secure origins.
 * Plain HTTP is permitted only for loopback development hosts.
 */
object SiteMediaPermissionPolicy {
    const val RESOURCE_AUDIO_CAPTURE = "android.webkit.resource.AUDIO_CAPTURE"
    const val RESOURCE_VIDEO_CAPTURE = "android.webkit.resource.VIDEO_CAPTURE"

    const val PERMISSION_RECORD_AUDIO = "android.permission.RECORD_AUDIO"
    const val PERMISSION_CAMERA = "android.permission.CAMERA"

    private val permissionByResource = mapOf(
        RESOURCE_AUDIO_CAPTURE to PERMISSION_RECORD_AUDIO,
        RESOURCE_VIDEO_CAPTURE to PERMISSION_CAMERA
    )

    private val labelByResource = mapOf(
        RESOURCE_AUDIO_CAPTURE to "麦克风",
        RESOURCE_VIDEO_CAPTURE to "摄像头"
    )

    fun createPlan(originValue: String, requestedResources: List<String>): SiteMediaPermissionPlan? {
        val origin = runCatching { URI(originValue) }.getOrNull() ?: return null
        val scheme = origin.scheme?.lowercase(Locale.ROOT) ?: return null
        val host = origin.host?.lowercase(Locale.ROOT) ?: return null
        val isLoopback = host in setOf("localhost", "127.0.0.1", "::1", "[::1]")
        val isSecure = scheme == "https" || (scheme == "http" && isLoopback)

        if (!isSecure || origin.rawUserInfo != null ||
            origin.rawQuery != null || origin.rawFragment != null ||
            origin.rawPath !in setOf(null, "", "/")
        ) {
            return null
        }

        val resources = requestedResources.distinct()
        if (resources.isEmpty() || resources.any { it !in permissionByResource }) return null

        val permissionMap = resources.associateWith { permissionByResource.getValue(it) }
        return SiteMediaPermissionPlan(
            origin = "${scheme}://${host}" + if (origin.port >= 0) ":${origin.port}" else "",
            permissionByResource = permissionMap,
            labelByResource = labelByResource
        )
    }
}
