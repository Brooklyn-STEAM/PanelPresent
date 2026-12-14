package org.brooklynsteam.panelpresent

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.webkit.CookieManager
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Draws PanelPresent's window as a TYPE_ACCESSIBILITY_OVERLAY (2032), which sits in a higher
 * display-area layer than Launcher3's Taskbar. This panel's firmware forces the status and
 * navigation bars to stay visible in every app, so we cover them instead of asking for them
 * to be hidden.
 *
 * Child order inside the root FrameLayout is load-bearing:
 *   [0] WebView
 *   [1] HTML5 full-screen custom view, while one is showing
 *   [last] the reveal hotspot, or the toolbar while it is up — always on top, so the gesture
 *          and the toolbar both survive full-screen video.
 */
class PresentOverlayService : AccessibilityService() {

    companion object {
        const val TAG = "PanelPresent"

        /** How long the corner must be held before the toolbar appears. */
        private const val REVEAL_HOLD_MS = 1500L

        /** The toolbar hides itself again after this long without a tap. */
        private const val TOOLBAR_IDLE_MS = 8000L

        /** Toolbar height, in dp. */
        private const val TOOLBAR_DP = 72

        /** Size of the invisible exit hotspot, in dp. */
        private const val HOTSPOT_DP = 120

        private const val DESKTOP_UA =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        @Volatile
        var instance: PresentOverlayService? = null
            private set
    }

    private val handler = Handler(Looper.getMainLooper())
    private val hideToolbarRunnable = Runnable { hideToolbar() }

    private var root: FrameLayout? = null
    private var hotspot: RevealHotspot? = null
    private var toolbar: View? = null
    private var webView: WebView? = null
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.i(TAG, "service connected")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        hide()
        instance = null
        Log.i(TAG, "service unbound")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        hide()
        instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally empty: this service only draws a window.
    }

    override fun onInterrupt() {
        // Intentionally empty.
    }

    fun isShowing(): Boolean = root != null

    /** Shows [url] full screen. If the overlay is already up, just navigates to [url]. */
    fun show(url: String, desktopMode: Boolean = false) {
        webView?.let {
            it.settings.userAgentString = if (desktopMode) DESKTOP_UA else null
            it.loadUrl(url)
            Log.i(TAG, "navigated to $url")
            return
        }

        val wm = getSystemService(WindowManager::class.java)
        val bounds = wm.currentWindowMetrics.bounds

        val container = FrameLayout(this)
        container.setBackgroundColor(Color.BLACK)

        val web = newWebView(desktopMode)
        container.addView(
            web,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        val corner = RevealHotspot(this, REVEAL_HOLD_MS) {
            Log.i(TAG, "reveal gesture completed")
            showToolbar()
        }
        container.addView(
            corner,
            FrameLayout.LayoutParams(dp(HOTSPOT_DP), dp(HOTSPOT_DP), Gravity.TOP or Gravity.END)
        )
        hotspot = corner

        val params = WindowManager.LayoutParams(
            bounds.width(),
            bounds.height(),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.OPAQUE
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            // Ignore the forced status/navigation bar insets entirely.
            fitInsetsTypes = 0
            fitInsetsSides = 0
        }

        try {
            wm.addView(container, params)
        } catch (e: Exception) {
            Log.e(TAG, "addView failed", e)
            web.destroy()
            return
        }

        root = container
        webView = web
        web.loadUrl(url)
        Log.i(TAG, "overlay added: ${bounds.width()}x${bounds.height()}, url=$url")
    }

    fun hide() {
        handler.removeCallbacks(hideToolbarRunnable)
        toolbar = null
        hotspot = null

        customView?.let { root?.removeView(it) }
        customView = null
        customViewCallback = null

        val web = webView
        webView = null
        val container = root ?: run {
            web?.destroy()
            return
        }
        root = null

        try {
            getSystemService(WindowManager::class.java).removeView(container)
        } catch (e: Exception) {
            Log.e(TAG, "removeView failed", e)
        }

        web?.let {
            it.stopLoading()
            it.loadUrl("about:blank")
            container.removeView(it)
            it.destroy()
        }
        Log.i(TAG, "overlay removed")
    }

    /**
     * Brings the launcher screen back to the front after the exit gesture, so ending a
     * presentation lands in PanelPresent rather than dumping the teacher onto the home screen.
     *
     * Only the exit gesture calls this. [hide] stays silent, because the Stop button is already
     * on the launcher, and because onUnbind/onDestroy must not resurrect an activity while the
     * service is going away.
     *
     * Android's background-activity-launch restrictions permit this: the app has a service
     * bound by the system, and its task is in Recents from the moveTaskToBack() on Present.
     */
    private fun returnToLauncher() {
        val intent = Intent(this, MainActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        )
        try {
            startActivity(intent)
            Log.i(TAG, "returned to launcher")
        } catch (e: Exception) {
            Log.e(TAG, "could not return to launcher", e)
        }
    }

    // ---- toolbar ----------------------------------------------------------

    /**
     * Slides in the controls after the corner hold. The hotspot is hidden while the toolbar is
     * up, so the two never overlap in the top-right corner, and comes back when it hides.
     *
     * Exit sits at the far left, away from the corner the finger just left, so releasing the
     * reveal hold can't land on it.
     */
    private fun showToolbar() {
        val container = root ?: return
        if (toolbar != null) {
            scheduleToolbarHide()
            return
        }

        val bar = buildToolbar()
        hotspot?.reset()
        hotspot?.visibility = View.GONE
        container.addView(
            bar,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(TOOLBAR_DP),
                Gravity.TOP
            )
        )
        toolbar = bar

        bar.alpha = 0f
        bar.translationY = -dp(TOOLBAR_DP).toFloat()
        bar.animate().alpha(1f).translationY(0f).setDuration(160).start()

        scheduleToolbarHide()
        Log.i(TAG, "toolbar shown")
    }

    private fun hideToolbar() {
        handler.removeCallbacks(hideToolbarRunnable)
        val bar = toolbar ?: return
        toolbar = null
        bar.animate()
            .alpha(0f)
            .translationY(-dp(TOOLBAR_DP).toFloat())
            .setDuration(160)
            .withEndAction {
                root?.removeView(bar)
                hotspot?.visibility = View.VISIBLE
            }
            .start()
        Log.i(TAG, "toolbar hidden")
    }

    /** Restarts the idle countdown, so the bar stays while it's being used. */
    private fun scheduleToolbarHide() {
        handler.removeCallbacks(hideToolbarRunnable)
        handler.postDelayed(hideToolbarRunnable, TOOLBAR_IDLE_MS)
    }

    private fun buildToolbar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            // A full-bleed brand-blue band: solid, so a page never ghosts through it, and square
            // cornered because it runs to the screen edge.
            setBackgroundColor(0xFF004BB6.toInt())
            setPadding(dp(24), 0, dp(24), 0)
            // Swallow taps on the bar itself so they never reach the page underneath.
            isClickable = true
        }

        // Exit is the primary action, and sits as far as it can from the corner the reveal
        // gesture was just released in.
        bar.addView(toolbarButton(R.string.tb_exit, primary = true) {
            hide()
            returnToLauncher()
        })
        bar.addView(toolbarButton(R.string.tb_back) {
            webView?.let { if (it.canGoBack()) it.goBack() }
            scheduleToolbarHide()
        }, spaced())
        bar.addView(toolbarButton(R.string.tb_refresh) {
            webView?.reload()
            scheduleToolbarHide()
        }, spaced())

        bar.addView(
            TextView(this).apply {
                text = webView?.url.orEmpty()
                Brand.body(this, 15f, Brand.white)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MIDDLE
                setPadding(dp(32), 0, dp(32), 0)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        bar.addView(toolbarButton(R.string.tb_hide) { hideToolbar() })
        return bar
    }

    private fun spaced() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { leftMargin = dp(12) }

    /**
     * White on blue, the reverse of the launcher's buttons: [primary] fills white with blue
     * text, the rest are white outlines on the band.
     */
    private fun toolbarButton(
        textRes: Int,
        primary: Boolean = false,
        onClick: () -> Unit
    ) = Button(this).apply {
        text = getString(textRes)
        Brand.display(this, 16f, if (primary) Brand.blue else Brand.white)
        background = if (primary) {
            Brand.fill(context, Brand.white, Brand.RADIUS_MD)
        } else {
            Brand.outline(context, 0x00000000, Brand.white, Brand.RADIUS_MD)
        }
        stateListAnimator = null
        minHeight = dp(48)
        setPadding(dp(24), 0, dp(24), 0)
        setOnClickListener { onClick() }
    }

    private fun newWebView(desktopMode: Boolean): WebView {
        val web = WebView(this)
        web.setBackgroundColor(Color.BLACK)

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
            if (desktopMode) userAgentString = DESKTOP_UA
        }

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(web, true)
        }

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean = false   // keep every navigation inside this WebView
        }

        web.webChromeClient = object : WebChromeClient() {
            /** HTML5 / YouTube full screen: stack the video view above the page. */
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                val container = root
                if (container == null || customView != null) {
                    callback.onCustomViewHidden()
                    return
                }
                customView = view
                customViewCallback = callback
                view.setBackgroundColor(Color.BLACK)
                // Index childCount - 1 keeps it above the WebView but below the exit hotspot.
                container.addView(
                    view,
                    container.childCount - 1,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                Log.i(TAG, "custom view shown")
            }

            override fun onHideCustomView() {
                val view = customView ?: return
                customView = null
                root?.removeView(view)
                // Null the field before the callback so a re-entrant call is a no-op.
                val callback = customViewCallback
                customViewCallback = null
                callback?.onCustomViewHidden()
                Log.i(TAG, "custom view hidden")
            }

            // JS dialogs can't be shown from a service context, so auto-dismiss them.
            override fun onJsAlert(
                view: WebView?, url: String?, message: String?, result: JsResult
            ): Boolean {
                Log.i(TAG, "js alert suppressed: $message")
                result.confirm()
                return true
            }

            override fun onJsConfirm(
                view: WebView?, url: String?, message: String?, result: JsResult
            ): Boolean {
                Log.i(TAG, "js confirm suppressed: $message")
                result.confirm()
                return true
            }

            override fun onJsBeforeUnload(
                view: WebView?, url: String?, message: String?, result: JsResult
            ): Boolean {
                Log.i(TAG, "js beforeunload suppressed: $message")
                result.confirm()
                return true
            }
        }

        return web
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
