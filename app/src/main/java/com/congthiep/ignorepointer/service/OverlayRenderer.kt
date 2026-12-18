package com.congthiep.ignorepointer.service

import com.congthiep.ignorepointer.domain.model.BlockZone
import com.congthiep.ignorepointer.domain.model.ZoneShape
import com.congthiep.ignorepointer.domain.model.ZoneStyle
import kotlin.math.min
import kotlin.math.roundToInt

/** Pixel rectangle in display coordinates (pure Kotlin so the diff logic is unit-testable). */
data class PxRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/**
 * Current logical display size and its rotation away from the natural orientation, in quarter turns
 * (same values as [android.view.Surface.ROTATION_0]..ROTATION_270).
 */
data class DisplaySize(val width: Int, val height: Int, val rotation: Int = 0) {
    private val quarterTurned: Boolean get() = rotation % 2 == 1
    val naturalWidth: Int get() = if (quarterTurned) height else width
    val naturalHeight: Int get() = if (quarterTurned) width else height
}

/** Unblock handle on the right screen edge. */
class HandleConfig(val yFraction: Float, val onUnlock: () -> Unit, val onMoved: (Float) -> Unit)

/** One overlay window for one zone. [remove] must remove the window whenever [show] returned true. */
interface ZoneWindow {
    val isBlur: Boolean
    fun show(zone: BlockZone, rect: PxRect): Boolean
    fun update(zone: BlockZone, rect: PxRect)
    fun remove()
}

interface HandleWindow {
    fun attach(config: HandleConfig, display: DisplaySize): Boolean
    fun bind(config: HandleConfig, display: DisplaySize)
    fun detach()
}

interface OverlayFactory {
    fun blurSupported(): Boolean
    fun zoneWindow(blur: Boolean): ZoneWindow
    fun handleWindow(): HandleWindow
}

/**
 * Diffs the wanted zones against the live windows. Invariant: every window that was successfully shown is
 * tracked until it is removed, so no overlay can outlive its zone (a leaked window blocks touches forever).
 */
class OverlayRenderer(private val factory: OverlayFactory) {
    private val windows = LinkedHashMap<String, ZoneWindow>()
    private var handle: HandleWindow? = null

    val liveZoneIds: Set<String> get() = windows.keys.toSet()
    val handleVisible: Boolean get() = handle != null

    fun render(zones: List<BlockZone>, handleConfig: HandleConfig?, display: DisplaySize) {
        val wanted = zones.associateBy { it.id }
        val stale = windows.keys.filter { it !in wanted }
        for (id in stale) windows.remove(id)?.remove()

        var added = false
        val blurSupported = factory.blurSupported()
        for ((id, zone) in wanted) {
            val rect = zone.toPxRect(display)
            val blur = zone.style == ZoneStyle.BLUR && blurSupported
            val existing = windows[id]
            if (existing != null && existing.isBlur == blur) {
                existing.update(zone, rect)
                continue
            }
            if (existing != null) {
                windows.remove(id)
                existing.remove()
            }
            val window = factory.zoneWindow(blur)
            if (window.show(zone, rect)) {
                windows[id] = window
                added = true
            }
        }
        syncHandle(if (windows.isEmpty()) null else handleConfig, added, display)
    }

    fun clear() {
        handle?.detach()
        handle = null
        val all = windows.values.toList()
        windows.clear()
        all.forEach { it.remove() }
    }

    /** The handle must stay above the zones, so it is re-added after any zone window was added. */
    private fun syncHandle(config: HandleConfig?, zonesAdded: Boolean, display: DisplaySize) {
        val current = handle
        if (config == null) {
            current?.detach()
            handle = null
            return
        }
        if (current != null && !zonesAdded) {
            current.bind(config, display)
            return
        }
        current?.detach()
        handle = null
        val window = factory.handleWindow()
        if (window.attach(config, display)) handle = window
    }
}

/**
 * Zone fractions (natural orientation) → pixels on the current, possibly rotated display. The zone stays on the
 * same part of the physical glass: it is rotated with the panel, never rescaled. Circles stay round (square of
 * the smaller side, centered in the zone's box).
 */
fun BlockZone.toPxRect(display: DisplaySize): PxRect {
    val w = display.naturalWidth.toFloat()
    val h = display.naturalHeight.toFloat()
    var l = left * w
    var t = top * h
    var r = right * w
    var b = bottom * h
    if (shape == ZoneShape.CIRCLE) {
        val side = min(r - l, b - t)
        val cx = (l + r) / 2f
        val cy = (t + b) / 2f
        l = cx - side / 2f
        r = cx + side / 2f
        t = cy - side / 2f
        b = cy + side / 2f
    }
    // Natural (x, y) → rotated logical coordinates.
    return when (display.rotation) {
        1 -> PxRect(t.roundToInt(), (w - r).roundToInt(), b.roundToInt(), (w - l).roundToInt())
        2 -> PxRect((w - r).roundToInt(), (h - b).roundToInt(), (w - l).roundToInt(), (h - t).roundToInt())
        3 -> PxRect((h - b).roundToInt(), l.roundToInt(), (h - t).roundToInt(), r.roundToInt())
        else -> PxRect(l.roundToInt(), t.roundToInt(), r.roundToInt(), b.roundToInt())
    }
}
