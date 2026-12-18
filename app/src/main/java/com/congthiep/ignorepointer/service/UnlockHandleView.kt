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
 * Unblock handle docked to the right screen edge.
 * - Collapsed: a thin red tab; tap it to pull out the padlock button (auto-tucks back after a few seconds).
 * - Expanded: tap the padlock to stop blocking.
 * - Drag the tab up/down to move it; the position is persisted through [HandleConfig.onMoved].
 * Two deliberate taps are needed to unblock, so the handle cannot be triggered by accident.
 */
@SuppressLint("ViewConstructor")
internal class UnlockHandleView(context: Context, private val wm: WindowManager) : View(context), HandleWindow {

    private val density = context.resources.displayMetrics.density
    private val tabWidth = 6 * density
    private val tabHeight = 52 * density
    private val collapsedWidth = (22 * density).roundToInt()
    private val expandedWidth = (64 * density).roundToInt()
    private val windowHeight = (60 * density).roundToInt()
    private val buttonRadius = 20 * density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private val tabPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(170, 183, 28, 28) }
    private val buttonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(225, 183, 28, 28) }
    private val icon = ContextCompat.getDrawable(context, R.drawable.ic_unblock)

    private var config: HandleConfig? = null
    private var displayHeight = 0
    private var expanded = false
    private val params = WindowManager.LayoutParams(
        collapsedWidth,
        windowHeight,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.END }

    private val collapseRunnable = Runnable { setExpanded(false) }

    init {
        contentDescription = context.getString(R.string.unlock_button)
    }

    /** See [ViewZoneWindow]: attachment is tracked explicitly so a quick add/remove never leaks the window. */
    private var added = false

    override fun attach(config: HandleConfig, display: DisplaySize): Boolean {
        this.config = config
        this.displayHeight = display.height
        params.y = yFor(config.yFraction)
        added = wmCall("handle addView") { wm.addView(this, params) }
        return added
    }

    override fun bind(config: HandleConfig, display: DisplaySize) {
        this.config = config
        this.displayHeight = display.height
        val y = yFor(config.yFraction)
        if (y != params.y && !dragging) {
            params.y = y
            relayout()
        }
    }

    override fun detach() {
        removeCallbacks(collapseRunnable)
        if (!added) return
        added = false
        wmCall("handle removeView") { wm.removeViewImmediate(this) }
    }

    private fun yFor(fraction: Float) =
        (fraction.coerceIn(0f, 1f) * displayHeight).roundToInt().coerceIn(0, (displayHeight - windowHeight).coerceAtLeast(0))

    private fun setExpanded(value: Boolean) {
        removeCallbacks(collapseRunnable)
        if (value) postDelayed(collapseRunnable, AUTO_COLLAPSE_MS)
        if (expanded == value) return
        expanded = value
        params.width = if (value) expandedWidth else collapsedWidth
        relayout()
        invalidate()
    }

    private fun relayout() {
        if (added) wmCall("handle updateViewLayout") { wm.updateViewLayout(this, params) }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val cy = height / 2f
        canvas.drawRoundRect(RectF(w - tabWidth, cy - tabHeight / 2, w, cy + tabHeight / 2), tabWidth, tabWidth, tabPaint)
        if (!expanded) return
        val cx = buttonRadius + 4 * density
        canvas.drawCircle(cx, cy, buttonRadius, buttonPaint)
        icon?.let {
            val half = (buttonRadius * 0.6f).roundToInt()
            it.setBounds(cx.roundToInt() - half, cy.roundToInt() - half, cx.roundToInt() + half, cy.roundToInt() + half)
            it.draw(canvas)
        }
    }

    private var downRawY = 0f
    private var downY = 0
    private var dragging = false

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawY = event.rawY
                downY = params.y
                dragging = false
                removeCallbacks(collapseRunnable)
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = event.rawY - downRawY
                if (!dragging && abs(dy) > touchSlop) dragging = true
                if (dragging) {
                    params.y = (downY + dy).roundToInt().coerceIn(0, (displayHeight - windowHeight).coerceAtLeast(0))
                    relayout()
                }
            }
            MotionEvent.ACTION_UP -> {
                if (dragging) {
                    dragging = false
                    if (displayHeight > 0) config?.onMoved?.invoke(params.y.toFloat() / displayHeight)
                    if (expanded) postDelayed(collapseRunnable, AUTO_COLLAPSE_MS)
                } else if (!expanded) {
                    setExpanded(true)
                } else if (event.x < width - tabWidth * 2) {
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
