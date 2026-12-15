package org.brooklynsteam.panelpresent

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Toast

/**
 * A trampoline: goes straight from a home-screen shortcut into the overlay, with no UI.
 *
 * Routing through [MainActivity] instead would build the whole launcher and then push it to
 * the back, which flashes on every tap. This activity has no window worth drawing, so it
 * finishes before anything is laid out.
 *
 * It is deliberately **not exported**. Pinned shortcuts are started by the launcher through
 * `LauncherApps`, which launches them as this package, so no other app can hand us a URL.
 */
class PresentActivity : Activity() {

    companion object {
        const val EXTRA_URL = "org.brooklynsteam.panelpresent.URL"
        const val EXTRA_DESKTOP = "org.brooklynsteam.panelpresent.DESKTOP"
        private const val TAG = "PanelPresent"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        route(intent)
        finish()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        route(intent)
        finish()
    }

    private fun route(intent: Intent?) {
        val url = intent?.getStringExtra(EXTRA_URL)?.takeIf { it.isNotBlank() }
            ?: intent?.dataString?.takeIf { it.isNotBlank() }
        if (url == null) {
            Log.w(TAG, "shortcut carried no url")
            openLauncher(null)
            return
        }

        val service = PresentOverlayService.instance
        if (service == null) {
            // Force-stopping or re-installing clears the accessibility binding, and a shortcut
            // is exactly where that bites. Hand the URL to the launcher rather than failing
            // silently on a blank screen.
            Log.w(TAG, "shortcut tapped with no service: $url")
            Toast.makeText(this, R.string.toast_not_enabled, Toast.LENGTH_LONG).show()
            openLauncher(url)
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }

        service.show(url, intent?.getBooleanExtra(EXTRA_DESKTOP, false) == true)
        Log.i(TAG, "presented from shortcut: $url")
    }

    private fun openLauncher(url: String?) {
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                if (url != null) putExtra(EXTRA_URL, url)
            }
        )
    }
}
