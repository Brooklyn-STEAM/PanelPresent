package org.brooklynsteam.panelpresent

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Launcher screen: a URL to present, saved sites, a desktop-user-agent toggle, Present/Stop,
 * and the accessibility status.
 *
 * All typing happens here — on this panel the IME draws *below* accessibility overlays, so
 * there is no way to type once the overlay is up.
 */
class MainActivity : Activity() {

    private companion object {
        const val PREFS = "panelpresent"
        const val KEY_SITES = "sites"
        const val KEY_DESKTOP = "desktop_mode"
        const val TEST_URL = "https://www.youtube.com/watch?v=aqz-KE-bpKQ"
    }

    private val prefs: SharedPreferences by lazy { getSharedPreferences(PREFS, MODE_PRIVATE) }

    private lateinit var status: TextView
    private lateinit var urlField: EditText
    private lateinit var desktopMode: CheckBox
    private lateinit var sitesContainer: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val pad = dp(24)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        column.addView(TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 24f
            setPadding(0, 0, 0, dp(12))
        })

        status = TextView(this).apply {
            textSize = 18f
            setPadding(0, 0, 0, pad)
        }
        column.addView(status)

        urlField = EditText(this).apply {
            hint = getString(R.string.url_hint)
            setText(TEST_URL)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine()
        }
        column.addView(urlField)

        desktopMode = CheckBox(this).apply {
            text = getString(R.string.desktop_mode)
            isChecked = prefs.getBoolean(KEY_DESKTOP, false)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean(KEY_DESKTOP, checked).apply()
            }
        }
        column.addView(desktopMode)

        column.addView(row(
            button(R.string.present) { present(urlField.text.toString()) },
            button(R.string.save_site) { saveCurrentUrl() },
            button(R.string.stop) {
                PresentOverlayService.instance?.hide()
                refreshStatus()
            }
        ))

        column.addView(TextView(this).apply {
            text = getString(R.string.saved_sites)
            textSize = 18f
            setPadding(0, pad, 0, dp(8))
        })

        sitesContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(sitesContainer)

        column.addView(button(R.string.open_a11y_settings) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })

        column.addView(TextView(this).apply {
            text = getString(R.string.exit_hint)
            setPadding(0, pad, 0, 0)
        })

        val scroll = ScrollView(this)
        scroll.addView(column)
        // targetSdk 36 is edge-to-edge, and this panel forces the status bar and taskbar to
        // stay visible, so inset the launcher past them by hand. The IME is included so the
        // URL field stays reachable while typing.
        scroll.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(
                WindowInsets.Type.systemBars() or
                    WindowInsets.Type.displayCutout() or
                    WindowInsets.Type.ime()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        renderSites()
    }

    // ---- saved sites -------------------------------------------------------

    private fun savedSites(): List<String> =
        prefs.getString(KEY_SITES, "").orEmpty()
            .split("\n")
            .filter { it.isNotBlank() }

    private fun writeSites(sites: List<String>) {
        prefs.edit().putString(KEY_SITES, sites.joinToString("\n")).apply()
    }

    private fun saveCurrentUrl() {
        val url = normalizeUrl(urlField.text.toString()) ?: run {
            toast(R.string.toast_no_url); return
        }
        urlField.setText(url)
        val sites = savedSites()
        if (url in sites) {
            toast(R.string.toast_already_saved)
            return
        }
        writeSites(sites + url)
        renderSites()
    }

    private fun renderSites() {
        sitesContainer.removeAllViews()
        val sites = savedSites()
        if (sites.isEmpty()) {
            sitesContainer.addView(TextView(this).apply {
                text = getString(R.string.no_saved_sites)
                setTextColor(Color.GRAY)
            })
            return
        }
        for (site in sites) {
            // The label presents the site; the ✕ removes it.
            val label = Button(this).apply {
                text = site
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setOnClickListener { present(site) }
                setOnLongClickListener { urlField.setText(site); true }
            }
            val remove = Button(this).apply {
                text = getString(R.string.remove)
                setOnClickListener {
                    writeSites(savedSites().filter { it != site })
                    renderSites()
                }
            }
            sitesContainer.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(remove)
            })
        }
    }

    // ---- presenting --------------------------------------------------------

    private fun present(raw: String) {
        val service = PresentOverlayService.instance
        if (service == null) {
            toast(R.string.toast_not_enabled)
            refreshStatus()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }

        val url = normalizeUrl(raw) ?: run { toast(R.string.toast_no_url); return }
        urlField.setText(url)

        service.show(url, desktopMode.isChecked)
        refreshStatus()
        // Get out of the way so the overlay is the only thing on screen.
        moveTaskToBack(true)
    }

    private fun refreshStatus() {
        val service = PresentOverlayService.instance
        status.text = when {
            service == null -> getString(R.string.status_disabled)
            service.isShowing() -> getString(R.string.status_showing)
            else -> getString(R.string.status_ready)
        }
    }

    /** Trims whitespace and adds `https://` when no scheme was typed. */
    private fun normalizeUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return if (trimmed.contains("://")) trimmed else "https://$trimmed"
    }

    // ---- tiny view helpers -------------------------------------------------

    private fun button(textRes: Int, onClick: () -> Unit) = Button(this).apply {
        text = getString(textRes)
        setOnClickListener { onClick() }
    }

    private fun row(vararg children: Button) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        for (child in children) {
            addView(child, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private fun toast(res: Int) = Toast.makeText(this, res, Toast.LENGTH_SHORT).show()

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
