package com.congthiep.ignorepointer.service

import android.content.Context
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.Surface
import android.view.WindowManager

/**
 * Android side of the overlay: window factory for [OverlayRenderer] and display size. Together with its window
 * helpers in this package it is the only code touching [WindowManager]. Main thread only.
 */
class OverlayController(private val context: Context) : OverlayFactory {

    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val renderer = OverlayRenderer(this)

    fun render(zones: List<com.congthiep.ignorepointer.domain.model.BlockZone>, handle: HandleConfig?, display: DisplaySize) =
        renderer.render(zones, handle, display)

    fun clear() = renderer.clear()

    @Suppress("DEPRECATION")
    fun displaySize(): DisplaySize {
        val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val rotation = display?.rotation ?: Surface.ROTATION_0
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = windowManager.currentWindowMetrics.bounds
            DisplaySize(b.width(), b.height(), rotation)
        } else {
            val metrics = android.util.DisplayMetrics()
            windowManager.defaultDisplay.getRealMetrics(metrics)
            DisplaySize(metrics.widthPixels, metrics.heightPixels, rotation)
        }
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

internal const val OVERLAY_FLAGS = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN

internal fun WindowManager.LayoutParams.applyFrame(rect: PxRect) {
    gravity = Gravity.TOP or Gravity.START
    x = rect.left
    y = rect.top
    width = rect.width
    height = rect.height
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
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
