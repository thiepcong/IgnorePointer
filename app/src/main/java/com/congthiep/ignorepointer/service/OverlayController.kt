package com.congthiep.ignorepointer.service

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.congthiep.ignorepointer.domain.model.BlockZone
import com.congthiep.ignorepointer.domain.model.ZoneStyle
import kotlin.math.roundToInt

/** Unblock handle on the right screen edge. */
class HandleConfig(val yFraction: Float, val onUnlock: () -> Unit, val onMoved: (Float) -> Unit)

/**
 * Owns every overlay window (zones + unblock handle). Together with its window helpers in this package it is
 * the only code touching [WindowManager]. Main thread only.
 */
class OverlayController(private val context: Context) {

    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val windows = HashMap<String, ZoneWindow>()
    private var handle: UnlockHandleView? = null

    fun render(zones: List<BlockZone>, handleConfig: HandleConfig?) {
        val bounds = displayBounds()
        val wanted = zones.associateBy { it.id }
        for (id in windows.keys - wanted.keys) windows.remove(id)?.remove()

        var added = false
        for ((id, zone) in wanted) {
            val rect = zone.toRect(bounds)
            val blur = zone.style == ZoneStyle.BLUR && blurSupported(windowManager)
            val existing = windows[id]
            if (existing != null && existing.isBlur == blur) {
                existing.update(zone, rect)
                continue
            }
            existing?.remove()
            windows.remove(id)
            val window = if (blur) BlurZoneWindow(context, windowManager) else ViewZoneWindow(context, windowManager)
            if (window.show(zone, rect)) {
                windows[id] = window
                added = true
            }
        }
        syncHandle(if (zones.isEmpty()) null else handleConfig, added, bounds)
    }

    fun clear() {
        removeHandle()
        windows.values.forEach { it.remove() }
        windows.clear()
    }

    /** The handle must stay above the zones, so it is re-added after any zone window was added. */
    private fun syncHandle(config: HandleConfig?, zonesAdded: Boolean, bounds: Rect) {
        if (config == null) {
            removeHandle()
            return
        }
        val current = handle
        if (current != null && !zonesAdded) {
            current.bind(config, bounds.height())
            return
        }
        removeHandle()
        val view = UnlockHandleView(context, windowManager)
        if (view.attach(config, bounds.height())) handle = view
    }

    private fun removeHandle() {
        handle?.detach()
        handle = null
    }

    @Suppress("DEPRECATION")
    private fun displayBounds(): Rect =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.bounds
        } else {
            val metrics = android.util.DisplayMetrics()
            windowManager.defaultDisplay.getRealMetrics(metrics)
            Rect(0, 0, metrics.widthPixels, metrics.heightPixels)
        }

    private fun BlockZone.toRect(bounds: Rect) = Rect(
        (left * bounds.width()).roundToInt(),
        (top * bounds.height()).roundToInt(),
        (right * bounds.width()).roundToInt(),
        (bottom * bounds.height()).roundToInt(),
    )
}

internal const val OVERLAY_TAG = "OverlayController"

internal fun blurSupported(wm: WindowManager): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && wm.isCrossWindowBlurEnabled

internal fun overlayParams(rect: Rect): WindowManager.LayoutParams =
    WindowManager.LayoutParams(
        rect.width(),
        rect.height(),
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).apply { applyFrame(rect) }

internal fun WindowManager.LayoutParams.applyFrame(rect: Rect) {
    gravity = Gravity.TOP or Gravity.START
    x = rect.left
    y = rect.top
    width = rect.width()
    height = rect.height()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    }
}

/** Runs a WindowManager call; teardown races (service unbound, token gone) are logged and reported as false. */
internal inline fun wmCall(what: String, block: () -> Unit): Boolean = try {
    block()
    true
} catch (e: IllegalStateException) {
    Log.w(OVERLAY_TAG, "$what skipped", e)
    false
} catch (e: WindowManager.BadTokenException) {
    Log.w(OVERLAY_TAG, "$what skipped", e)
    false
} catch (e: IllegalArgumentException) {
    // removeView/updateViewLayout on a view that is no longer attached.
    Log.w(OVERLAY_TAG, "$what skipped", e)
    false
}

internal fun View.isAttached(): Boolean = isAttachedToWindow
