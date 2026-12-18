package com.congthiep.ignorepointer.service

import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Region
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.congthiep.ignorepointer.domain.model.BlockZone
import com.congthiep.ignorepointer.domain.model.ZoneShape
import com.congthiep.ignorepointer.domain.model.ZoneStyle
import kotlin.math.min
import kotlin.math.roundToInt

/** Plain WindowManager view: tint / frosted / invisible zones. */
internal class ViewZoneWindow(context: Context, private val wm: WindowManager) : ZoneWindow {
    override val isBlur = false
    private val view = ZoneView(context)
    private var rect: PxRect? = null

    // Tracked explicitly: isAttachedToWindow only turns true on the first traversal, so a window removed in the
    // same frame it was added would otherwise be skipped and leak (an invisible window blocking touches forever).
    private var added = false

    override fun show(zone: BlockZone, rect: PxRect): Boolean {
        view.bind(zone, drawFill = true)
        added = wmCall("addView") { wm.addView(view, overlayParams(rect)) }
        if (added) this.rect = rect
        return added
    }

    override fun update(zone: BlockZone, rect: PxRect): Boolean {
        if (!added) return false
        view.bind(zone, drawFill = true)
        if (rect == this.rect) return true
        if (!wmCall("updateViewLayout") { wm.updateViewLayout(view, overlayParams(rect)) }) return false
        this.rect = rect
        return true
    }

    override fun remove() {
        if (!added) return
        added = false
        wmCall("removeView") { wm.removeViewImmediate(view) }
    }
}

/**
 * Real blur of what is under the zone. Background blur is only reachable through a [android.view.Window],
 * so the zone is a [Dialog] whose window uses the accessibility-overlay type.
 */
internal class BlurZoneWindow(private val context: Context, private val wm: WindowManager) : ZoneWindow {
    override val isBlur = true
    private var dialog: Dialog? = null
    private val view = ZoneView(context)

    override fun show(zone: BlockZone, rect: PxRect): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        val d = Dialog(context, android.R.style.Theme_Translucent_NoTitleBar)
        d.setCancelable(false)
        view.bind(zone, drawFill = false)
        d.setContentView(view)
        val window = d.window ?: return false
        window.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.addFlags(
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        )
        dialog = d
        applyLook(zone, rect)
        if (!wmCall("blur dialog show") { d.show() }) {
            dialog = null
            return false
        }
        return true
    }

    override fun update(zone: BlockZone, rect: PxRect): Boolean {
        view.bind(zone, drawFill = false)
        return applyLook(zone, rect)
    }

    private fun applyLook(zone: BlockZone, rect: PxRect): Boolean {
        val window = (dialog ?: return false).window ?: return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        val density = context.resources.displayMetrics.density
        window.setBackgroundDrawable(
            GradientDrawable().apply {
                // The blur region follows the background's rounded outline.
                cornerRadius = cornerRadiusPx(zone.shape, rect.width.toFloat(), rect.height.toFloat(), density)
                setColor(withAlpha(zone.color, zone.opacity * BLUR_TINT_FACTOR))
            },
        )
        window.setBackgroundBlurRadius((BLUR_RADIUS_DP * density).roundToInt())
        val attrs = window.attributes
        attrs.applyFrame(rect)
        return wmCall("blur dialog layout") { window.attributes = attrs }
    }

    override fun remove() {
        val d = dialog ?: return
        dialog = null
        wmCall("blur dialog dismiss") { d.dismiss() }
    }

    private companion object {
        const val BLUR_RADIUS_DP = 24
        const val BLUR_TINT_FACTOR = 0.5f
    }
}

/**
 * Consumes every touch / mouse / stylus event in its window. On Android 14+ the window's touchable region is
 * narrowed to the zone's shape, so touches just outside a circle reach the app below.
 */
internal class ZoneView(context: Context) : View(context) {
    private var zone: BlockZone? = null
    private var drawFill = true
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val density = context.resources.displayMetrics.density

    init {
        background = ColorDrawable(Color.TRANSPARENT)
    }

    fun bind(zone: BlockZone, drawFill: Boolean) {
        if (zone == this.zone && drawFill == this.drawFill) return
        this.zone = zone
        this.drawFill = drawFill
        rebuild()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = rebuild()

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        rebuild()
    }

    private fun rebuild() {
        val z = zone ?: return
        path.reset()
        shapePath(path, z.shape, width.toFloat(), height.toFloat(), density)
        updateTouchRegion(z)
        invalidate()
    }

    private fun updateTouchRegion(z: BlockZone) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || width == 0 || height == 0) return
        val surface = rootSurfaceControl ?: return
        if (z.shape == ZoneShape.RECT) {
            surface.setTouchableRegion(null)
        } else {
            surface.setTouchableRegion(Region().apply { setPath(path, Region(0, 0, width, height)) })
        }
    }

    override fun onDraw(canvas: Canvas) {
        val z = zone ?: return
        if (!drawFill) return
        when (z.style) {
            ZoneStyle.INVISIBLE -> return
            ZoneStyle.TINT -> paint.color = withAlpha(z.color, z.opacity)
            // Frosted fallback where real blur is unavailable: near-opaque light layer tinted by the zone color.
            ZoneStyle.BLUR -> {
                paint.color = Color.argb(FROSTED_ALPHA, 225, 228, 232)
                canvas.drawPath(path, paint)
                paint.color = withAlpha(z.color, z.opacity * 0.5f)
            }
        }
        canvas.drawPath(path, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean = true

    override fun onGenericMotionEvent(event: MotionEvent): Boolean = true

    override fun onHoverEvent(event: MotionEvent): Boolean = true

    private companion object {
        const val FROSTED_ALPHA = 235
    }
}

internal fun cornerRadiusPx(shape: ZoneShape, w: Float, h: Float, density: Float): Float = when (shape) {
    ZoneShape.RECT -> 0f
    ZoneShape.ROUNDED -> min(ROUNDED_RADIUS_DP * density, min(w, h) / 2f)
    ZoneShape.OVAL, ZoneShape.CIRCLE -> min(w, h) / 2f
}

internal fun shapePath(path: Path, shape: ZoneShape, w: Float, h: Float, density: Float) {
    val r = RectF(0f, 0f, w, h)
    when (shape) {
        ZoneShape.RECT -> path.addRect(r, Path.Direction.CW)
        ZoneShape.ROUNDED -> cornerRadiusPx(shape, w, h, density).let { path.addRoundRect(r, it, it, Path.Direction.CW) }
        ZoneShape.OVAL, ZoneShape.CIRCLE -> path.addOval(r, Path.Direction.CW)
    }
}

internal fun withAlpha(color: Int, alpha: Float): Int =
    Color.argb((alpha.coerceIn(0f, 1f) * 255).roundToInt(), Color.red(color), Color.green(color), Color.blue(color))

private const val ROUNDED_RADIUS_DP = 20f
