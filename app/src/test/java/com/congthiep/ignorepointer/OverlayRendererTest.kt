package com.congthiep.ignorepointer

import com.congthiep.ignorepointer.domain.model.BlockZone
import com.congthiep.ignorepointer.domain.model.ZoneShape
import com.congthiep.ignorepointer.domain.model.ZoneStyle
import com.congthiep.ignorepointer.service.DisplaySize
import com.congthiep.ignorepointer.service.HandleConfig
import com.congthiep.ignorepointer.service.HandleWindow
import com.congthiep.ignorepointer.service.OverlayFactory
import com.congthiep.ignorepointer.service.OverlayRenderer
import com.congthiep.ignorepointer.service.PxRect
import com.congthiep.ignorepointer.service.ZoneWindow
import com.congthiep.ignorepointer.service.toPxRect
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fake window system: tracks which windows are really on screen, like WindowManager would. */
private class FakeWm(var blur: Boolean = false, var failNextShow: Boolean = false) : OverlayFactory {
    val liveZones = mutableListOf<FakeZone>()
    val liveHandles = mutableListOf<FakeHandle>()
    val events = mutableListOf<String>()

    inner class FakeZone(override val isBlur: Boolean) : ZoneWindow {
        var zone: BlockZone? = null
        var rect: PxRect? = null
        override fun show(zone: BlockZone, rect: PxRect): Boolean {
            if (failNextShow) {
                failNextShow = false
                return false
            }
            check(this !in liveZones) { "shown twice" }
            this.zone = zone
            this.rect = rect
            liveZones += this
            events += "add:${zone.id}"
            return true
        }

        override fun update(zone: BlockZone, rect: PxRect) {
            check(this in liveZones) { "update on removed window" }
            this.zone = zone
            this.rect = rect
        }

        override fun remove() {
            check(liveZones.remove(this)) { "removed a window that is not live" }
            events += "remove:${zone?.id}"
        }
    }

    inner class FakeHandle : HandleWindow {
        var display: DisplaySize? = null
        override fun attach(config: HandleConfig, display: DisplaySize): Boolean {
            liveHandles += this
            this.display = display
            events += "handle+"
            return true
        }

        override fun bind(config: HandleConfig, display: DisplaySize) {
            check(this in liveHandles)
            this.display = display
        }

        override fun detach() {
            check(liveHandles.remove(this)) { "detached a handle that is not live" }
            events += "handle-"
        }
    }

    override fun blurSupported() = blur
    override fun zoneWindow(blur: Boolean): ZoneWindow = FakeZone(blur)
    override fun handleWindow(): HandleWindow = FakeHandle()
}

class OverlayRendererTest {
    private val portrait = DisplaySize(1080, 2340, rotation = 0)
    private val landscape = DisplaySize(2340, 1080, rotation = 1)
    private val handle = HandleConfig(0.4f, {}, {})

    private fun zone(id: String, l: Float = 0f, t: Float = 0f, r: Float = 0.5f, b: Float = 0.5f, shape: ZoneShape = ZoneShape.RECT, style: ZoneStyle = ZoneStyle.TINT) =
        BlockZone(id, id, l, t, r, b, shape = shape, style = style)

    @Test
    fun randomRenderSequencesNeverLeakWindows() {
        val wm = FakeWm()
        val renderer = OverlayRenderer(wm)
        val rnd = Random(42)
        val pool = (0 until 6).map { zone("z$it", l = it * 0.1f, r = it * 0.1f + 0.2f) }
        repeat(2000) {
            wm.blur = rnd.nextBoolean()
            wm.failNextShow = rnd.nextInt(10) == 0
            val zones = pool.filter { rnd.nextBoolean() }
                .map { if (rnd.nextBoolean()) it.copy(style = ZoneStyle.entries.random(rnd)) else it }
            val display = if (rnd.nextBoolean()) portrait else landscape
            val cfg = if (rnd.nextInt(4) == 0) null else handle
            renderer.render(zones, cfg, display)

            // Every live window belongs to exactly one wanted zone; nothing else is on screen.
            val liveIds = wm.liveZones.map { it.zone!!.id }
            assertEquals(liveIds.size, liveIds.toSet().size)
            assertEquals(renderer.liveZoneIds, liveIds.toSet())
            assertTrue(zones.map { it.id }.containsAll(liveIds))
            assertTrue(wm.liveHandles.size <= 1)
            assertEquals(cfg != null && liveIds.isNotEmpty(), wm.liveHandles.size == 1)
        }
        renderer.clear()
        assertTrue(wm.liveZones.isEmpty())
        assertTrue(wm.liveHandles.isEmpty())
    }

    @Test
    fun failedShowIsRetriedOnNextRender() {
        val wm = FakeWm(failNextShow = true)
        val renderer = OverlayRenderer(wm)
        renderer.render(listOf(zone("a")), handle, portrait)
        assertTrue(wm.liveZones.isEmpty())
        assertFalse(renderer.handleVisible)
        renderer.render(listOf(zone("a")), handle, portrait)
        assertEquals(listOf("a"), wm.liveZones.map { it.zone!!.id })
        assertTrue(renderer.handleVisible)
    }

    @Test
    fun rotationKeepsZonesOnTheSamePhysicalSpot() {
        val wm = FakeWm()
        val renderer = OverlayRenderer(wm)
        // Bottom-left quarter of the natural (portrait) screen.
        val z = zone("a", 0f, 0.5f, 0.5f, 1f)
        renderer.render(listOf(z), handle, portrait)
        assertEquals(PxRect(0, 1170, 540, 2340), wm.liveZones.single().rect)
        // ROTATION_90: natural left edge is at the bottom, natural bottom is on the right; size is unchanged.
        renderer.render(listOf(z), handle, landscape)
        assertEquals(1, wm.liveZones.size)
        assertEquals(PxRect(1170, 540, 2340, 1080), wm.liveZones.single().rect)
        // ROTATION_270: natural left edge is at the top, natural bottom on the left.
        renderer.render(listOf(z), handle, DisplaySize(2340, 1080, rotation = 3))
        assertEquals(PxRect(0, 0, 1170, 540), wm.liveZones.single().rect)
        // ROTATION_180: upside down.
        renderer.render(listOf(z), handle, DisplaySize(1080, 2340, rotation = 2))
        assertEquals(PxRect(540, 0, 1080, 1170), wm.liveZones.single().rect)
        assertEquals(DisplaySize(1080, 2340, rotation = 2), wm.liveHandles.single().display)
    }

    @Test
    fun rotatedRectKeepsItsPixelSize() {
        val z = zone("a", 0.1f, 0.2f, 0.4f, 0.3f)
        val p = z.toPxRect(portrait)
        for (rotation in 1..3) {
            val size = if (rotation % 2 == 1) DisplaySize(2340, 1080, rotation) else DisplaySize(1080, 2340, rotation)
            val r = z.toPxRect(size)
            if (rotation % 2 == 1) {
                assertEquals(p.width, r.height)
                assertEquals(p.height, r.width)
            } else {
                assertEquals(p.width, r.width)
                assertEquals(p.height, r.height)
            }
        }
    }

    @Test
    fun handleIsReAddedAboveNewZones() {
        val wm = FakeWm()
        val renderer = OverlayRenderer(wm)
        renderer.render(listOf(zone("a")), handle, portrait)
        wm.events.clear()
        renderer.render(listOf(zone("a"), zone("b")), handle, portrait)
        assertEquals(listOf("add:b", "handle-", "handle+"), wm.events)
        wm.events.clear()
        renderer.render(listOf(zone("a"), zone("b", r = 0.9f)), handle, portrait)
        assertTrue(wm.events.isEmpty())
    }

    @Test
    fun switchingToRealBlurReplacesTheWindow() {
        val wm = FakeWm(blur = true)
        val renderer = OverlayRenderer(wm)
        renderer.render(listOf(zone("a")), null, portrait)
        renderer.render(listOf(zone("a", style = ZoneStyle.BLUR)), null, portrait)
        assertTrue(wm.liveZones.single().isBlur)
        renderer.render(listOf(zone("a")), null, portrait)
        assertFalse(wm.liveZones.single().isBlur)
    }

    @Test
    fun circlesStayRoundOnAnyAspectRatio() {
        val c = zone("c", 0.25f, 0.25f, 0.75f, 0.75f, shape = ZoneShape.CIRCLE)
        val p = c.toPxRect(portrait)
        assertEquals(p.width, p.height)
        assertEquals(540, p.width)
        val l = c.toPxRect(landscape)
        assertEquals(l.width, l.height)
        assertEquals(540, l.width)
        assertEquals(1170, (l.left + l.right) / 2)
    }
}
