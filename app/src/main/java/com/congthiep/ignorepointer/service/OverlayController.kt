package com.congthiep.ignorepointer.service

import android.content.Context
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.WindowManager

/**
 * Android side of the overlay: window factory for [OverlayRenderer] and display size. Together with its window
 * helpers in this package it is the only code touching [WindowManager]. Main thread only.
 */
class OverlayController(private val context: Context) : OverlayFactory {

    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val renderer = OverlayRenderer(this)

    fun render(zones: List<com.congthiep.ignorepointer.domain.model.BlockZone>, handle: HandleConfig?, display: DisplaySize): Boolean =
        renderer.render(zones, handle, display)

    fun clear() = renderer.clear()

    /**
     * Size, rotation and density all come from the same [Display] snapshot, so they are always consistent with each
     * other (WindowMetrics of a service context can lag behind rotation or follow an activity's multi-window bounds).
     */
    @Suppress("DEPRECATION")
    fun displaySize(): DisplaySize {
        val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
            ?: return DisplaySize(0, 0)
        val metrics = DisplayMetrics()
        display.getRealMetrics(metrics)
        return DisplaySize(metrics.widthPixels, metrics.heightPixels, display.rotation, metrics.densityDpi)
    }

    /** Cross-window blur can be switched off at runtime (battery saver, developer options). */
    fun addBlurListener(listener: (Boolean) -> Unit): (() -> Unit)? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        val consumer = java.util.function.Consumer<Boolean> { listener(it) }
        windowManager.addCrossWindowBlurEnabledListener(consumer)
        return { windowManager.removeCrossWindowBlurEnabledListener(consumer) }
    }

    override fun blurSupported(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && windowManager.isCrossWindowBlurEnabled

    override fun zoneWindow(blur: Boolean): ZoneWindow =
        if (blur) BlurZoneWindow(context, windowManager) else ViewZoneWindow(context, windowManager)

    override fun handleWindow(): HandleWindow = UnlockHandleView(context, windowManager)
}

internal const val OVERLAY_TAG = "OverlayController"

internal fun overlayParams(rect: PxRect): WindowManager.LayoutParams =
    WindowManager.LayoutParams(
        rect.width,
        rect.height,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        OVERLAY_FLAGS,
        PixelFormat.TRANSLUCENT,
    ).apply { applyFrame(rect) }

/**
 * FLAG_SPLIT_TOUCH is essential: without it, once a (ghost) touch lands in a zone every further finger anywhere on the
 * screen is routed to that zone window too, so the whole phone "freezes" until the ghost touch lifts, and a ghost touch
 * landing in a zone during a real gesture can be merged into the app's gesture as a pinch.
 */
internal const val OVERLAY_FLAGS = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
    WindowManager.LayoutParams.FLAG_SPLIT_TOUCH or
    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN

internal fun WindowManager.LayoutParams.applyFrame(rect: PxRect) {
    gravity = Gravity.TOP or Gravity.START
    x = rect.left
    y = rect.top
    width = rect.width
    height = rect.height
    applyCutoutMode()
}

/** Without this, a NO_LIMITS window is clipped to the cutout-safe area and the notch strip is not covered. */
internal fun WindowManager.LayoutParams.applyCutoutMode() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }
}

/** Runs a WindowManager call; teardown races (service unbound, token gone, view gone) are logged and reported as false. */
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
    Log.w(OVERLAY_TAG, "$what skipped", e)
    false
}
