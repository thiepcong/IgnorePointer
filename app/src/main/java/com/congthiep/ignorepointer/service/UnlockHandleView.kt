package com.congthiep.ignorepointer.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import androidx.core.content.ContextCompat
import com.congthiep.ignorepointer.R
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Unblock handle pinned to the device's physical (natural) right edge, see [handleFrame].
 * - Collapsed: a thin red tab; tap it to pull out the padlock button (auto-tucks back after a few seconds).
 * - Expanded: tap the padlock to stop blocking.
 * - Drag the tab along its edge to move it; the position is persisted through [HandleConfig.onMoved].
 * Two deliberate taps are needed to unblock, so the handle cannot be triggered by accident.
 *
 * Drawing and hit-testing use a canonical frame (edge on the right, length vertical) rotated to the current edge.
 */
@SuppressLint("ViewConstructor")
internal class UnlockHandleView(context: Context, private val wm: WindowManager) : View(context), HandleWindow {

    private val density = context.resources.displayMetrics.density
    private val tabThickness = 6 * density
    private val tabLength = 52 * density
    private val collapsedThickness = (22 * density).roundToInt()
    private val expandedThickness = (64 * density).roundToInt()
    private val length = (60 * density).roundToInt()
    private val buttonRadius = 20 * density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private val tabPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(170, 183, 28, 28) }
    private val buttonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(225, 183, 28, 28) }
    private val icon = ContextCompat.getDrawable(context, R.drawable.ic_unblock)

    private var config: HandleConfig? = null
    private var display = DisplaySize(0, 0)
    private var fraction = 0f
    private var expanded = false
    private val params = WindowManager.LayoutParams(
        collapsedThickness,
        length,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        OVERLAY_FLAGS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        applyCutoutMode()
    }

    private val collapseRunnable = Runnable { setExpanded(false) }

    /** See [ViewZoneWindow]: attachment is tracked explicitly so a quick add/remove never leaks the window. */
    private var added = false

    init {
        contentDescription = context.getString(R.string.unlock_button)
    }

    override fun attach(config: HandleConfig, display: DisplaySize): Boolean {
        this.config = config
        this.display = display
        fraction = config.yFraction
        applyFrame()
        added = wmCall("handle addView") { wm.addView(this, params) }
        return added
    }

    override fun bind(config: HandleConfig, display: DisplaySize) {
        this.config = config
        if (dragging) return
        if (display == this.display && config.yFraction == fraction) return
        this.display = display
        fraction = config.yFraction
        applyFrame()
        relayout()
        invalidate()
    }

    override fun detach() {
        removeCallbacks(collapseRunnable)
        if (!added) return
        added = false
        wmCall("handle removeView") { wm.removeViewImmediate(this) }
    }

    private fun applyFrame() {
        val thickness = if (expanded) expandedThickness else collapsedThickness
        val frame = handleFrame(display, fraction, length, thickness)
        params.x = frame.left
        params.y = frame.top
        params.width = frame.width
        params.height = frame.height
    }

    private fun setExpanded(value: Boolean) {
        removeCallbacks(collapseRunnable)
        if (value) postDelayed(collapseRunnable, AUTO_COLLAPSE_MS)
        if (expanded == value) return
        expanded = value
        applyFrame()
        relayout()
        invalidate()
    }

    private fun relayout() {
        if (added) wmCall("handle updateViewLayout") { wm.updateViewLayout(this, params) }
    }

    override fun onDraw(canvas: Canvas) {
        canvas.save()
        // Canonical frame: width = thickness (edge on the right), height = length.
        when (display.rotation) {
            1 -> { canvas.translate(0f, height.toFloat()); canvas.rotate(-90f) }
            2 -> { canvas.translate(width.toFloat(), height.toFloat()); canvas.rotate(180f) }
            3 -> { canvas.translate(width.toFloat(), 0f); canvas.rotate(90f) }
        }
        val quarter = display.rotation % 2 == 1
        val t = (if (quarter) height else width).toFloat()
        val l = (if (quarter) width else height).toFloat()
        val center = l / 2f
        canvas.drawRoundRect(RectF(t - tabThickness, center - tabLength / 2, t, center + tabLength / 2), tabThickness, tabThickness, tabPaint)
        if (expanded) {
            val cx = buttonRadius + 4 * density
            canvas.drawCircle(cx, center, buttonRadius, buttonPaint)
            icon?.let {
                // Keep the padlock upright on screen.
                canvas.save()
                canvas.rotate(90f * display.rotation, cx, center)
                val half = (buttonRadius * 0.6f).roundToInt()
                it.setBounds(cx.roundToInt() - half, center.roundToInt() - half, cx.roundToInt() + half, center.roundToInt() + half)
                it.draw(canvas)
                canvas.restore()
            }
        }
        canvas.restore()
    }

    /** Distance from the outer (screen) edge inward, in px. */
    private fun inwardDistance(x: Float, y: Float): Float = when (display.rotation) {
        1 -> y
        2 -> x
        3 -> height - y
        else -> width - x
    }

    private var downRawX = 0f
    private var downRawY = 0f
    private var downFraction = 0f
    private var dragging = false

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                downFraction = fraction
                dragging = false
                removeCallbacks(collapseRunnable)
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                if (!dragging && maxOf(abs(dx), abs(dy)) > touchSlop) dragging = true
                if (dragging) {
                    fraction = (downFraction + handleFractionDelta(display, dx, dy)).coerceIn(0f, 1f)
                    applyFrame()
                    relayout()
                }
            }
            MotionEvent.ACTION_UP -> {
                if (dragging) {
                    dragging = false
                    config?.onMoved?.invoke(fraction)
                    if (expanded) postDelayed(collapseRunnable, AUTO_COLLAPSE_MS)
                } else if (!expanded) {
                    setExpanded(true)
                } else if (inwardDistance(event.x, event.y) > tabThickness * 2) {
                    setExpanded(false)
                    config?.onUnlock?.invoke()
                } else {
                    setExpanded(false)
                }
            }
            MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        if (expanded) config?.onUnlock?.invoke() else setExpanded(true)
        return true
    }

    private companion object {
        const val AUTO_COLLAPSE_MS = 3500L
    }
}
