package com.kushan.browser.files

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.webkit.ValueCallback
import android.webkit.WebChromeClient

/** Owns the pending WebView file callback and Android picker result translation. */
class FileChooserCoordinator {
    private var pendingCallback: ValueCallback<Array<Uri>>? = null

    fun createChooserIntent(
        callback: ValueCallback<Array<Uri>>?,
        params: WebChromeClient.FileChooserParams?
    ): Intent {
        pendingCallback?.onReceiveValue(null)
        pendingCallback = callback

        val acceptedTypes = params?.acceptTypes
            ?.filter { it.isNotBlank() }
            .orEmpty()
        val pickerIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = if (acceptedTypes.size == 1) acceptedTypes.first() else "*/*"
            if (acceptedTypes.size > 1) {
                putExtra(Intent.EXTRA_MIME_TYPES, acceptedTypes.toTypedArray())
            }
            putExtra(
                Intent.EXTRA_ALLOW_MULTIPLE,
                params?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
            )
        }
        return Intent.createChooser(pickerIntent, "选择文件")
    }

    fun onPickerResult(resultCode: Int, data: Intent?) {
        val callback = pendingCallback ?: return
        pendingCallback = null

        if (resultCode != Activity.RESULT_OK || data == null) {
            callback.onReceiveValue(null)
            return
        }

        val clip = data.clipData
        val selected = when {
            clip != null && clip.itemCount > 0 ->
                Array(clip.itemCount) { index -> clip.getItemAt(index).uri }
            data.data != null -> arrayOf(data.data!!)
            else -> null
        }
        callback.onReceiveValue(selected)
    }

    fun cancelPending() {
        pendingCallback?.onReceiveValue(null)
        pendingCallback = null
    }
}
