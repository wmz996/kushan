package com.kushan.browser.privacy

import android.app.Activity
import android.content.pm.PackageManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.widget.Toast
import androidx.appcompat.app.AlertDialog

/**
 * Owns the presentation and lifecycle of website-origin permission prompts.
 *
 * WebView permission policy/coordinators remain independent of the Activity.
 * The Activity supplies only Android runtime permission launchers and forwards
 * their results back here.
 */
class SitePermissionPromptController(
    private val activity: Activity,
    private val launchMediaPermissions: (Array<String>) -> Unit,
    private val launchLocationPermissions: (Array<String>) -> Unit
) {
    private enum class RuntimePermissionFlow {
        NONE,
        MEDIA,
        LOCATION
    }

    private val mediaCoordinator = SiteMediaPermissionCoordinator()
    private val geolocationCoordinator = SiteGeolocationPermissionCoordinator()

    private var pendingMediaRequest: PermissionRequest? = null
    private var pendingMediaTabId: Int? = null
    private var pendingMediaDialog: AlertDialog? = null

    private var pendingLocationTabId: Int? = null
    private var pendingLocationOrigin: String? = null
    private var pendingLocationDialog: AlertDialog? = null

    // Keep the launcher reserved even if its tab closes while Android's permission
    // sheet is visible. A second website request must not reuse the same launcher.
    private var runtimePermissionFlow = RuntimePermissionFlow.NONE
    private var destroyed = false

    val hasPendingRequest: Boolean
        get() = mediaCoordinator.hasPending ||
            geolocationCoordinator.hasPending ||
            runtimePermissionFlow != RuntimePermissionFlow.NONE

    fun requestMedia(tabId: Int, request: PermissionRequest) {
        if (destroyed || geolocationCoordinator.hasPending ||
            runtimePermissionFlow != RuntimePermissionFlow.NONE
        ) {
            runCatching { request.deny() }
            showMessage("另一个网站权限请求尚未处理")
            return
        }

        val prompt = mediaCoordinator.begin(tabId, request) { permission ->
            activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        } ?: run {
            showMessage("来源不安全、资源不支持，或已有权限请求正在处理")
            return
        }

        pendingMediaRequest = request
        pendingMediaTabId = tabId

        val dialog = AlertDialog.Builder(activity)
            .setTitle("网站权限请求")
            .setMessage(
                "${prompt.origin} 请求使用：${prompt.labels.joinToString("、")}。" +
                    "\n\n只有此请求列出的资源会被授权；Android 系统权限也必须允许。" +
                    "\n\n枯山不会自动允许其他网站访问摄像头或麦克风。"
            )
            .setNegativeButton("拒绝") { _, _ -> denyMediaPrompt() }
            .setPositiveButton("继续") { _, _ ->
                if (prompt.androidPermissionsToRequest.isEmpty()) {
                    mediaCoordinator.complete(emptySet())
                    clearPendingMedia()
                } else {
                    runtimePermissionFlow = RuntimePermissionFlow.MEDIA
                    try {
                        launchMediaPermissions(prompt.androidPermissionsToRequest)
                    } catch (_: Exception) {
                        runtimePermissionFlow = RuntimePermissionFlow.NONE
                        mediaCoordinator.deny()
                        clearPendingMedia()
                        showMessage("无法请求 Android 系统权限")
                    }
                }
            }
            .setOnCancelListener { denyMediaPrompt() }
            .create()

        pendingMediaDialog = dialog
        dialog.setOnDismissListener {
            if (pendingMediaDialog === dialog) pendingMediaDialog = null
        }
        dialog.show()
    }

    fun requestGeolocation(
        tabId: Int,
        origin: String,
        callback: GeolocationPermissions.Callback
    ) {
        if (destroyed || mediaCoordinator.hasPending ||
            runtimePermissionFlow != RuntimePermissionFlow.NONE
        ) {
            runCatching { callback.invoke(origin, false, false) }
            showMessage("另一个网站权限请求尚未处理")
            return
        }

        val prompt = geolocationCoordinator.begin(
            tabId = tabId,
            origin = origin,
            callback = callback,
            hasAndroidPermission = { permission ->
                activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
            }
        ) ?: run {
            showMessage("位置请求来源不安全，或另一个位置请求尚未处理")
            return
        }

        pendingLocationTabId = tabId
        pendingLocationOrigin = origin

        val dialog = AlertDialog.Builder(activity)
            .setTitle("网站位置权限")
            .setMessage(
                "${prompt.origin} 请求获取当前位置。" +
                    "\n\n你可以在 Android 系统权限弹窗中选择大致位置或精确位置。" +
                    "\n\n本次网站授权不会被记住；下一次请求仍需要你确认。枯山不会申请后台位置权限。"
            )
            .setNegativeButton("拒绝") { _, _ -> denyLocationPrompt() }
            .setPositiveButton("继续") { _, _ ->
                if (prompt.androidPermissionsToRequest.isEmpty()) {
                    geolocationCoordinator.complete(emptySet())
                    clearPendingLocation()
                } else {
                    runtimePermissionFlow = RuntimePermissionFlow.LOCATION
                    try {
                        launchLocationPermissions(prompt.androidPermissionsToRequest)
                    } catch (_: Exception) {
                        runtimePermissionFlow = RuntimePermissionFlow.NONE
                        geolocationCoordinator.deny()
                        clearPendingLocation()
                        showMessage("无法请求 Android 位置权限")
                    }
                }
            }
            .setOnCancelListener { denyLocationPrompt() }
            .create()

        pendingLocationDialog = dialog
        dialog.setOnDismissListener {
            if (pendingLocationDialog === dialog) pendingLocationDialog = null
        }
        dialog.show()
    }

    fun completeMediaRuntimePermissions(grantedPermissions: Set<String>) {
        if (runtimePermissionFlow == RuntimePermissionFlow.MEDIA) {
            runtimePermissionFlow = RuntimePermissionFlow.NONE
        }
        mediaCoordinator.complete(grantedPermissions)
        clearPendingMedia()
    }

    fun completeLocationRuntimePermissions(grantedPermissions: Set<String>) {
        if (runtimePermissionFlow == RuntimePermissionFlow.LOCATION) {
            runtimePermissionFlow = RuntimePermissionFlow.NONE
        }
        geolocationCoordinator.complete(grantedPermissions)
        clearPendingLocation()
    }

    /** Called when Android reports that the WebView no longer wants its media request. */
    fun cancelMediaRequest(request: PermissionRequest) {
        mediaCoordinator.cancel(request)
        if (pendingMediaRequest === request) {
            pendingMediaDialog?.dismiss()
            clearPendingMedia()
        }
    }

    /**
     * Android's WebChromeClient callback has no origin or tab parameters.
     * Only one site prompt can be outstanding, so reject that one request.
     */
    fun hideGeolocationPrompt() {
        geolocationCoordinator.deny()
        pendingLocationDialog?.dismiss()
        clearPendingLocation()
    }

    fun cancelForTab(tabId: Int) {
        mediaCoordinator.cancelForTab(tabId)
        geolocationCoordinator.cancelForTab(tabId)

        if (pendingMediaTabId == tabId) {
            pendingMediaDialog?.dismiss()
            clearPendingMedia()
        }
        if (pendingLocationTabId == tabId) {
            pendingLocationDialog?.dismiss()
            clearPendingLocation()
        }
        // Do not clear runtimePermissionFlow here. The Android sheet may still be
        // active; its eventual Activity Result callback releases the launcher.
    }

    /** Deny all unfinished website requests before the owning Activity is destroyed. */
    fun destroy() {
        if (destroyed) return
        destroyed = true
        mediaCoordinator.deny()
        geolocationCoordinator.deny()
        pendingMediaDialog?.dismiss()
        pendingLocationDialog?.dismiss()
        clearPendingMedia()
        clearPendingLocation()
        runtimePermissionFlow = RuntimePermissionFlow.NONE
    }

    private fun denyMediaPrompt() {
        mediaCoordinator.deny()
        clearPendingMedia()
    }

    private fun denyLocationPrompt() {
        geolocationCoordinator.deny()
        clearPendingLocation()
    }

    private fun clearPendingMedia() {
        pendingMediaRequest = null
        pendingMediaTabId = null
        pendingMediaDialog = null
    }

    private fun clearPendingLocation() {
        pendingLocationTabId = null
        pendingLocationOrigin = null
        pendingLocationDialog = null
    }

    private fun showMessage(message: String) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
    }
}
