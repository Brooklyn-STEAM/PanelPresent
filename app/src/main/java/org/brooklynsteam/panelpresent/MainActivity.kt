package org.brooklynsteam.panelpresent

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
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
 *
 * Styling comes from [Brand]. The column is capped and centred because the panel is 1920 dp
 * wide, which would otherwise stretch a line of text across two metres of glass.
 */
class MainActivity : Activity() {

    private companion object {
        const val PREFS = "panelpresent"
        const val KEY_SITES = "sites"
        const val KEY_DESKTOP = "desktop_mode"
        const val TEST_URL = "https://www.youtube.com/watch?v=aqz-KE-bpKQ"

        /** Keeps running text near the brand's 65-character measure on a 4K panel. */
        const val MAX_COLUMN_DP = 760f
    }

    private val prefs: SharedPreferences by lazy { getSharedPreferences(PREFS, MODE_PRIVATE) }

    private lateinit var status: TextView
    private lateinit var urlField: EditText
    private lateinit var desktopMode: CheckBox
    private lateinit var sitesContainer: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val gutter = Brand.space(this, 7)
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        column.addView(header())
        gap(column, 6)

        status = TextView(this)
        column.addView(status, wrapRow())
        gap(column, 6)

        urlField = EditText(this).apply {
            hint = getString(R.string.url_hint)
            setText(TEST_URL)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine()
            background = Brand.fill(context, Brand.gray, Brand.RADIUS_SM)
            Brand.body(this, 17f, Brand.black)
            setHintTextColor(Brand.inkMuted)
            val p = Brand.space(context, 4)
            setPadding(p, p, p, p)
        }
        column.addView(urlField, matchRow())
        gap(column, 3)

        desktopMode = CheckBox(this).apply {
            text = getString(R.string.desktop_mode)
            isChecked = prefs.getBoolean(KEY_DESKTOP, false)
            buttonTintList = ColorStateList.valueOf(Brand.blue)
            Brand.body(this, 16f, Brand.inkMuted)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean(KEY_DESKTOP, checked).apply()
            }
        }
        column.addView(desktopMode)
        gap(column, 5)

        column.addView(buttonRow())
        gap(column, 7)

        column.addView(heading(R.string.saved_sites))
        gap(column, 4)

        sitesContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(sitesContainer, matchRow())
        gap(column, 7)

        column.addView(
            Brand.secondaryButton(button(R.string.open_a11y_settings) {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }),
            matchRow()
        )
        gap(column, 5)

        column.addView(helpCard(), matchRow())

        // Centre the column and cap its width; the panel is far wider than any sane measure.
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Brand.white)
            setPadding(gutter, Brand.space(this@MainActivity, 6), gutter, gutter)
        }
        val capped = minOf(
            Brand.dp(this, MAX_COLUMN_DP),
            resources.displayMetrics.widthPixels - gutter * 2
        )
        wrapper.addView(column, LinearLayout.LayoutParams(capped, ViewGroup.LayoutParams.WRAP_CONTENT))

        val scroll = ScrollView(this).apply { setBackgroundColor(Brand.white) }
        scroll.addView(wrapper)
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
        prefillFrom(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        prefillFrom(intent)
    }

    /** A shortcut that could not present hands its URL here rather than dying silently. */
    private fun prefillFrom(intent: Intent?) {
        intent?.getStringExtra(PresentActivity.EXTRA_URL)
            ?.takeIf { it.isNotBlank() }
            ?.let { urlField.setText(it) }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        renderSites()
    }

    // ---- chrome ------------------------------------------------------------

    /** The app mark beside the name: the launcher foreground on a brand-blue tile. */
    private fun header(): View {
        val markSize = Brand.dp(this, 76f)
        val mark = FrameLayout(this).apply {
            background = Brand.fill(context, Brand.blue, Brand.RADIUS_LG)
            addView(
                ImageView(context).apply {
                    setImageResource(R.drawable.ic_launcher_foreground)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                },
                FrameLayout.LayoutParams(markSize, markSize)
            )
        }

        val words = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Explicit WRAP_CONTENT: a vertical LinearLayout hands children MATCH_PARENT by
            // default, which contributes nothing to a WRAP_CONTENT parent — the 72 dp rule
            // below would then set the width and clip the name.
            addView(TextView(context).apply {
                text = getString(R.string.app_name)
                Brand.display(this, 36f, Brand.blue, tracking = 0.01f, caps = false)
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            addView(
                Brand.rule(context),
                LinearLayout.LayoutParams(Brand.dp(context, 72f), Brand.dp(context, 3f)).apply {
                    topMargin = Brand.space(context, 2)
                }
            )
        }

        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(mark, LinearLayout.LayoutParams(markSize, markSize))
            addView(words, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = Brand.space(context, 5) })
        }
    }

    private fun heading(textRes: Int): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(TextView(context).apply {
            text = getString(textRes)
            Brand.display(this, 20f, Brand.black, tracking = 0.08f)
        })
        addView(
            Brand.rule(context),
            LinearLayout.LayoutParams(Brand.dp(context, 48f), Brand.dp(context, 3f)).apply {
                topMargin = Brand.space(context, 2)
            }
        )
    }

    private fun buttonRow(): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val present = Brand.primaryButton(button(R.string.present) {
            present(urlField.text.toString())
        })
        val save = Brand.secondaryButton(button(R.string.save_site) { saveCurrentUrl() })
        val stop = Brand.secondaryButton(button(R.string.stop) {
            PresentOverlayService.instance?.hide()
            refreshStatus()
        })
        row.addView(present, weighted(2f))
        row.addView(save, weighted(1f, leftGap = true))
        row.addView(stop, weighted(1f, leftGap = true))
        return row
    }

    private fun helpCard(): View = TextView(this).apply {
        text = getString(R.string.exit_hint)
        Brand.body(this, 15f, Brand.inkMuted)
        setLineSpacing(0f, 1.4f)
        background = Brand.fill(context, Brand.gray, Brand.RADIUS_LG)
        val p = Brand.space(context, 5)
        setPadding(p, p, p, p)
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
                Brand.body(this, 15f, Brand.mediumGray)
            })
            return
        }
        for (site in sites) {
            // A card: tap it to present, long-press to copy the URL up, ✕ to forget it.
            val label = TextView(this).apply {
                text = site
                Brand.body(this, 16f, Brand.black)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            }
            val pin = Brand.secondaryButton(button(R.string.pin_to_home) {
                pinToHome(site)
            })
            val remove = Brand.secondaryButton(button(R.string.remove) {
                writeSites(savedSites().filter { it != site })
                renderSites()
            }).apply {
                // The ✕ is not in Dosis, so this one button stays on the body face.
                Brand.body(this, 18f, Brand.blue)
                minWidth = Brand.dp(context, 56f)
                setPadding(0, 0, 0, 0)
            }

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Brand.fill(context, Brand.gray, Brand.RADIUS_LG)
                val p = Brand.space(context, 4)
                setPadding(p, p, p, p)
                setOnClickListener { present(site) }
                setOnLongClickListener { urlField.setText(site); true }
                addView(label, LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                ))
                addView(pin, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = Brand.space(this@MainActivity, 3) })
                addView(remove)
            }
            sitesContainer.addView(card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = Brand.space(this@MainActivity, 3) })
        }
    }

    /**
     * The home screen shows its own confirmation, so a true return only means the request was
     * made. The desktop toggle is captured now and baked into the shortcut.
     */
    private fun pinToHome(site: String) {
        if (!Shortcuts.supported(this)) {
            toast(R.string.toast_pin_unsupported)
            return
        }
        if (Shortcuts.pin(this, site, desktopMode.isChecked)) {
            Toast.makeText(
                this,
                getString(R.string.toast_pinned, Shortcuts.label(site)),
                Toast.LENGTH_SHORT
            ).show()
        } else {
            toast(R.string.toast_pin_unsupported)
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
        val (text, fill) = when {
            service == null -> getString(R.string.status_disabled) to Brand.red
            service.isShowing() -> getString(R.string.status_showing) to Brand.green
            else -> getString(R.string.status_ready) to Brand.gray
        }
        status.text = text
        Brand.pill(status, fill)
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

    private fun gap(parent: LinearLayout, step: Int) {
        parent.addView(View(this), LinearLayout.LayoutParams(1, Brand.space(this, step)))
    }

    private fun matchRow() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    )

    private fun wrapRow() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
    )

    private fun weighted(weight: Float, leftGap: Boolean = false) =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight).apply {
            if (leftGap) leftMargin = Brand.space(this@MainActivity, 3)
        }

    private fun toast(res: Int) = Toast.makeText(this, res, Toast.LENGTH_SHORT).show()
}
