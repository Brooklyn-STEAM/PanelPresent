package org.brooklynsteam.panelpresent

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.View
import android.widget.Button
import android.widget.TextView

/**
 * The Brooklyn STEAM Center brand, as far as a views-only app can carry it.
 *
 * Colours mirror `res/values/colors.xml` so view code reads as a colour rather than a lookup;
 * change both together. Radii and spacing follow the system's fixed scales, and display type is
 * always Dosis in ALL CAPS while body copy stays on the device's nearest Helvetica.
 */
object Brand {

    // ---- colour ------------------------------------------------------------

    val blue = 0xFF004BB6.toInt()
    val gray = 0xFFE6E6E6.toInt()
    val black = 0xFF000000.toInt()
    val white = 0xFFFFFFFF.toInt()
    val inkMuted = 0xFF5C5D60.toInt()
    val mediumGray = 0xFF76777A.toInt()
    val red = 0xFFFF2D2D.toInt()
    val green = 0xFF2AD03D.toInt()

    /** Not brand tokens: ripple washes, which the system has no token for. */
    private val washOnBlue = 0x44FFFFFF
    private val washOnWhite = 0x33004BB6

    // ---- scales ------------------------------------------------------------

    const val RADIUS_SM = 6f
    const val RADIUS_MD = 12f
    const val RADIUS_LG = 16f
    const val RADIUS_XL = 24f
    const val RADIUS_FULL = 9999f

    /** space-1 .. space-9, in dp. Index 0 is unused so the names line up with the system. */
    private val SPACE = intArrayOf(0, 4, 8, 12, 16, 24, 32, 48, 64, 96)

    fun space(context: Context, step: Int): Int = dp(context, SPACE[step].toFloat())

    fun dp(context: Context, value: Float): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, value, context.resources.displayMetrics
    ).toInt()

    // ---- type --------------------------------------------------------------

    private fun displayFace(context: Context): Typeface? =
        runCatching { context.resources.getFont(R.font.dosis_regular) }.getOrNull()

    /**
     * Titles, headings, labels and button text: Dosis, ALL CAPS by default.
     *
     * [caps] exists for proper nouns whose own capitalisation carries meaning — the app
     * wordmark reads as PanelPresent, and upper-casing it loses the seam between the words.
     */
    fun display(
        view: TextView,
        sizeSp: Float,
        color: Int,
        tracking: Float = 0.04f,
        caps: Boolean = true
    ) {
        displayFace(view.context)?.let { view.typeface = it }
        view.isAllCaps = caps
        view.letterSpacing = tracking
        view.textSize = sizeSp
        view.setTextColor(color)
    }

    /** Running text. The brand's Helvetica stack resolves to whatever face the device has. */
    fun body(view: TextView, sizeSp: Float, color: Int) {
        view.typeface = Typeface.SANS_SERIF
        view.textSize = sizeSp
        view.setTextColor(color)
    }

    // ---- shapes ------------------------------------------------------------

    fun fill(context: Context, color: Int, radiusDp: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(context, radiusDp).toFloat()
        }

    /** Borders over shadows: the system has no shadow tokens. */
    fun outline(
        context: Context,
        fillColor: Int,
        strokeColor: Int,
        radiusDp: Float,
        strokeDp: Float = 1.5f
    ): GradientDrawable = fill(context, fillColor, radiusDp).apply {
        setStroke(dp(context, strokeDp), strokeColor)
    }

    private fun pressable(context: Context, base: Drawable, wash: Int): Drawable =
        RippleDrawable(ColorStateList.valueOf(wash), base, null)

    // ---- components --------------------------------------------------------

    /** The brand rule: the underline borrowed from the logo. One per heading. */
    fun rule(context: Context, widthDp: Int = 72): View = View(context).apply {
        background = fill(context, blue, RADIUS_FULL)
    }

    fun primaryButton(button: Button) = button.apply {
        display(this, 17f, white)
        background = pressable(context, fill(context, blue, RADIUS_MD), washOnBlue)
        stateListAnimator = null
        minHeight = dp(context, 56f)
        setPadding(space(context, 5), 0, space(context, 5), 0)
    }

    fun secondaryButton(button: Button) = button.apply {
        display(this, 17f, blue)
        background = pressable(context, outline(context, white, blue, RADIUS_MD), washOnWhite)
        stateListAnimator = null
        minHeight = dp(context, 56f)
        setPadding(space(context, 5), 0, space(context, 5), 0)
    }

    /** A pill tag: radius-full, a brand or secondary fill, always black text. */
    fun pill(view: TextView, fillColor: Int) = view.apply {
        body(this, 15f, black)
        background = fill(context, fillColor, RADIUS_FULL)
        setPadding(space(context, 4), space(context, 2), space(context, 4), space(context, 2))
    }
}
