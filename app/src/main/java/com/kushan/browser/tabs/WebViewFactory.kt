package com.kushan.browser.tabs

import android.content.Context
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import com.kushan.browser.Web

/** Single creation path for browser WebViews and their baseline settings. */
object WebViewFactory {
    fun create(context: Context, desktop: Boolean): WebView {
        return WebView(context).apply {
            Web.configure(this, desktop)
            setBackgroundColor(Color.parseColor("#101314"))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            visibility = View.GONE
        }
    }
}
