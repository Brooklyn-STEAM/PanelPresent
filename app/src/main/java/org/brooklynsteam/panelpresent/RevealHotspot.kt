package org.brooklynsteam.panelpresent

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View

/**
 * The invisible corner target that summons the presenting toolbar. It stays completely
 * transparent until it is touched, so it never marks up a presentation.
 *
 * Two ways in, both starting in this corner:
 *
 *  - **Hold** for [holdMs]. A ring fills clockwise as you hold, so the gesture shows its own
 *    progress and a teacher can see it is working. Lifting early rewinds the ring.
 *  - **Drag inward** — left, down, or diagonally — past [DRAG_REVEAL_DP]. This fires as soon
 *    as the threshold is crossed, for anyone who would rather not wait out the hold.
 *
 * Progress is measured against [SystemClock.uptimeMillis], deliberately **not** a
 * ValueAnimator. Animator durations are multiplied by the system's animator_duration_scale,
 * which is 0.5 on this panel and can be 0 when a user turns animations off — that would finish
 * the hold instantly and turn a stray tap into a reveal. Wall-clock timing keeps the gesture
 * exactly as long as it claims to be, whatever that setting says.
 */
class RevealHotspot(
    context: Context,
    private val holdMs: Long,
    private val onReveal: () -> Unit
) : View(context) {

    private companion object {
        /** How far the finger must travel inward for the drag shortcut, in dp. */
        const val DRAG_REVEAL_DP = 64f

        /** How long an aborted ring takes to run back to empty. */
        const val REWIND_MS = 180f

        const val RING_RADIUS_DP = 34f
        const val RING_STROKE_DP = 6f

        /** The ring reaches full opacity a third of the way through the hold. */
        const val FADE_IN_FRACTION = 3f
    }

    private val density = resources.displayMetrics.density
    private val dragThresholdPx = DRAG_REVEAL_DP * density
    private val radiusPx = RING_RADIUS_DP * density
    private val strokePx = RING_STROKE_DP * density

    private val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.BLACK
    }
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
        color = Color.WHITE
    }
    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
        strokeCap = Paint.Cap.ROUND
        color = Color.WHITE
    }
    private val arcBounds = RectF()

    private var progress = 0f

    private var downX = 0f
    private var downY = 0f
    private var isDown = false
    private var triggered = false

    private var holdStart = 0L
    private var rewindStart = 0L
    private var rewindFrom = 0f

    /** Fills the ring over [holdMs] of real time, then fires. */
    private val holdFrame = object : Runnable {
        override fun run() {
            if (!isDown || triggered) return
            val elapsed = SystemClock.uptimeMillis() - holdStart
            progress = (elapsed.toFloat() / holdMs).coerceIn(0f, 1f)
            invalidate()
            if (progress >= 1f) fire() else postOnAnimation(this)
        }
    }

    /** Runs an aborted ring back to empty, so it doesn't leave a mark on the page. */
    private val rewindFrame = object : Runnable {
        override fun run() {
            val t = ((SystemClock.uptimeMillis() - rewindStart) / REWIND_MS).coerceIn(0f, 1f)
            progress = rewindFrom * (1f - t)
            invalidate()
            if (t < 1f) postOnAnimation(this)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                isDown = true
                triggered = false
                removeCallbacks(rewindFrame)
                holdStart = SystemClock.uptimeMillis()
                progress = 0f
                postOnAnimation(holdFrame)
            }

            MotionEvent.ACTION_MOVE -> {
                if (!triggered) {
                    // Inward from the top-right corner means leftward or downward, so take
                    // whichever of the two has travelled further. A diagonal satisfies both.
                    val inward = maxOf(downX - event.x, event.y - downY)
                    if (inward >= dragThresholdPx) fire()
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isDown = false
                removeCallbacks(holdFrame)
                if (!triggered) rewind()
            }
        }
        return true
    }

    private fun rewind() {
        if (progress <= 0f) return
        rewindFrom = progress
        rewindStart = SystemClock.uptimeMillis()
        removeCallbacks(rewindFrame)
        postOnAnimation(rewindFrame)
    }

    private fun fire() {
        triggered = true
        reset()
        onReveal()
    }

    override fun onDraw(canvas: Canvas) {
        if (progress <= 0f) return

        val alpha = (progress * FADE_IN_FRACTION).coerceAtMost(1f)
        val cx = width / 2f
        val cy = height / 2f

        scrimPaint.alpha = (alpha * 110).toInt()
        canvas.drawCircle(cx, cy, radiusPx + strokePx, scrimPaint)

        trackPaint.alpha = (alpha * 70).toInt()
        canvas.drawCircle(cx, cy, radiusPx, trackPaint)

        progressPaint.alpha = (alpha * 255).toInt()
        arcBounds.set(cx - radiusPx, cy - radiusPx, cx + radiusPx, cy + radiusPx)
        canvas.drawArc(arcBounds, -90f, 360f * progress, false, progressPaint)
    }

    /** Clears any part-drawn ring, for when the toolbar takes over. */
    fun reset() {
        removeCallbacks(holdFrame)
        removeCallbacks(rewindFrame)
        isDown = false
        progress = 0f
        invalidate()
    }
}
