package com.dexronic.pixonmaster

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Message
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * Pixonmaster — the whole game runs edge to edge in a fullscreen WebView.
 * The logo splash stays up until the first page is ready, and the game surface
 * is inset by the display cutout so nothing hides behind a notch.
 */
class MainActivity : Activity() {

    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        web = WebView(this)
        web.setBackgroundColor(0xFF0E0F14.toInt())
        // Hidden until the first page paints, so the launch splash shows instead
        // of an empty window.
        web.visibility = View.INVISIBLE

        with(web.settings) {
            // Marks the window as the game's own app, so the Dexronic SDK signs
            // the player in with a code instead of a redirect that could never
            // come back to this window — and tells Dexronic which surface this
            // is: an APK exported from a WebGame, not a launcher.
            userAgentString = userAgentString + " DexronicApp/1.0 DexronicAndroid/1.0"
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_DEFAULT
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = false
            displayZoomControls = false
            setSupportZoom(false)
            // window.open (the Dexronic sign-in page) must reach the system
            // browser instead of being dropped by the WebView.
            setSupportMultipleWindows(true)
            textZoom = 100
            allowFileAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }

        web.webChromeClient = object : WebChromeClient() {
            // The Dexronic SDK opens the sign-in page with window.open. It goes to
            // the system browser, and this window stays on the game so the SDK's
            // poll can finish the sign-in — a WebView that swallowed the popup
            // would leave the player signed in nowhere.
            override fun onCreateWindow(
                view: WebView,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message
            ): Boolean {
                val popup = WebView(this@MainActivity)
                popup.settings.javaScriptEnabled = true
                popup.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        v: WebView,
                        request: WebResourceRequest
                    ): Boolean {
                        openOutside(request.url)
                        v.destroy()
                        return true
                    }
                }
                (resultMsg.obj as WebView.WebViewTransport).webView = popup
                resultMsg.sendToTarget()
                return true
            }
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val gameHost = Uri.parse(getString(R.string.start_url)).host
                if (request.url.host == gameHost) return false
                openOutside(request.url)
                return true
            }

            override fun onPageFinished(view: WebView, url: String) {
                view.visibility = View.VISIBLE
                hideSystemBars()
            }
        }

        // Edge to edge, but never under the notch: the cutout inset becomes
        // padding on the game surface.
        web.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val cut = insets.getInsets(WindowInsets.Type.displayCutout())
                view.setPadding(cut.left, cut.top, cut.right, cut.bottom)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                insets.displayCutout?.let { cut ->
                    view.setPadding(
                        cut.safeInsetLeft,
                        cut.safeInsetTop,
                        cut.safeInsetRight,
                        cut.safeInsetBottom
                    )
                }
            } else {
                @Suppress("DEPRECATION")
                view.setPadding(
                    insets.systemWindowInsetLeft,
                    insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight,
                    insets.systemWindowInsetBottom
                )
            }
            insets
        }

        setContentView(web)

        if (savedInstanceState != null) {
            web.restoreState(savedInstanceState)
            web.visibility = View.VISIBLE
        } else {
            web.loadUrl(getString(R.string.start_url))
        }
        hideSystemBars()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    /**
     * Opens an address outside the game. A Dexronic app link goes to the
     * launcher app, with Android's own browser fallback when that app is not
     * installed; every other address goes to the browser. An address that
     * nothing can open is ignored, because a link must never take the game down.
     */
    private fun openOutside(url: Uri) {
        if (url.scheme == "intent") {
            try {
                val parsed = Intent.parseUri(url.toString(), Intent.URI_INTENT_SCHEME)
                try {
                    startActivity(parsed)
                } catch (missing: Exception) {
                    val fallback = parsed.getStringExtra("browser_fallback_url")
                    if (!fallback.isNullOrEmpty()) {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fallback)))
                    }
                }
            } catch (error: Exception) {
            }
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, url))
        } catch (error: Exception) {
        }
    }

    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.let { controller ->
                controller.hide(WindowInsets.Type.systemBars())
                controller.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
    }
}
