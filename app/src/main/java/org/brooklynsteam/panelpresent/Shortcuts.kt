package org.brooklynsteam.panelpresent

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Icon
import android.net.Uri

/**
 * Home-screen shortcuts for saved sites: one tap on the panel's home screen goes straight to
 * a page, full screen, without passing through the launcher.
 */
object Shortcuts {

    /** Adaptive icons are masked hard; keep the drawing inside the middle two thirds. */
    private const val ICON_PX = 324
    private const val LETTER_FRACTION = 0.34f

    fun supported(context: Context): Boolean =
        context.getSystemService(ShortcutManager::class.java)
            ?.isRequestPinShortcutSupported == true

    /**
     * Asks the launcher to pin [url]. The system shows its own confirmation, so this returns
     * as soon as the request is made, not when the user accepts.
     *
     * [desktop] is captured now rather than read at launch, so a shortcut keeps presenting the
     * way it did when it was pinned even if the launcher's toggle changes later.
     */
    fun pin(context: Context, url: String, desktop: Boolean): Boolean {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return false
        if (!manager.isRequestPinShortcutSupported) return false

        val label = label(url)
        val shortcut = ShortcutInfo.Builder(context, "site:$url")
            .setShortLabel(label)
            .setLongLabel(url)
            .setIcon(icon(context, label))
            .setIntent(
                Intent(context, PresentActivity::class.java)
                    .setAction(Intent.ACTION_VIEW)
                    .putExtra(PresentActivity.EXTRA_URL, url)
                    .putExtra(PresentActivity.EXTRA_DESKTOP, desktop)
            )
            .build()

        return manager.requestPinShortcut(shortcut, null)
    }

    /**
     * The last path segment, which is what actually distinguishes several decks on one host;
     * the host itself when there is no path.
     */
    fun label(url: String): String {
        val uri = runCatching { Uri.parse(url) }.getOrNull()
        val segment = uri?.pathSegments?.lastOrNull { it.isNotBlank() }
        val raw = segment ?: uri?.host?.removePrefix("www.") ?: url
        return raw.replace('-', ' ').replace('_', ' ').trim().take(28)
    }

    private fun icon(context: Context, label: String): Icon {
        val bitmap = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Brand.blue)

        val letter = label.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Brand.white
            textAlign = Paint.Align.CENTER
            textSize = ICON_PX * LETTER_FRACTION
            Brand.displayTypeface(context)?.let { typeface = it }
        }
        val baseline = ICON_PX / 2f - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(letter, ICON_PX / 2f, baseline, paint)

        return Icon.createWithAdaptiveBitmap(bitmap)
    }
}
