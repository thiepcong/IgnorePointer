package com.congthiep.touchprobe

import android.app.UiAutomation
import android.content.Intent
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Simulates a ghost touch inside an IgnorePointer zone together with a real finger outside it, the way a broken
 * digitizer does. Requires IgnorePointer enabled with a zone covering [IN] and not covering [OUT]
 * (instrumentation args `inX,inY,outX,outY`). The accessibility services are NOT suppressed during the test.
 */
@RunWith(AndroidJUnit4::class)
class MultiTouchThroughOverlayTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val ui: UiAutomation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private val args = InstrumentationRegistry.getArguments()
    private val inX = args.getString("inX", "300").toFloat()
    private val inY = args.getString("inY", "1630").toFloat()
    private val outX = args.getString("outX", "800").toFloat()
    private val outY = args.getString("outY", "1000").toFloat()

    @Before
    fun launchProbe() {
        val intent = Intent(instrumentation.targetContext, ProbeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        instrumentation.startActivitySync(intent)
        instrumentation.waitForIdleSync()
        SystemClock.sleep(1500)
        ProbeActivity.events.clear()
    }

    private fun event(downTime: Long, action: Int, points: List<Pair<Float, Float>>): MotionEvent {
        val props = points.indices.map { i -> MotionEvent.PointerProperties().apply { id = i; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val coords = points.map { (x, y) -> MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = 1f } }
        return MotionEvent.obtain(
            downTime, SystemClock.uptimeMillis(), action, points.size,
            props.toTypedArray(), coords.toTypedArray(), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
        )
    }

    private fun inject(e: MotionEvent) {
        assertTrue("inject failed", ui.injectInputEvent(e, true))
        e.recycle()
        SystemClock.sleep(30)
    }

    private fun pointerDown(index: Int) = MotionEvent.ACTION_POINTER_DOWN or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
    private fun pointerUp(index: Int) = MotionEvent.ACTION_POINTER_UP or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)

    private fun settle(): List<ProbeActivity.Recorded> {
        SystemClock.sleep(500)
        instrumentation.waitForIdleSync()
        return ProbeActivity.events.toList()
    }

    @Test
    fun tapInsideZoneIsBlocked() {
        val t = SystemClock.uptimeMillis()
        inject(event(t, MotionEvent.ACTION_DOWN, listOf(inX to inY)))
        inject(event(t, MotionEvent.ACTION_UP, listOf(inX to inY)))
        assertEquals(emptyList<ProbeActivity.Recorded>(), settle())
    }

    @Test
    fun tapOutsideZoneReachesTheApp() {
        val t = SystemClock.uptimeMillis()
        inject(event(t, MotionEvent.ACTION_DOWN, listOf(outX to outY)))
        inject(event(t, MotionEvent.ACTION_UP, listOf(outX to outY)))
        val got = settle()
        assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP), got.map { it.action })
    }

    /** Ghost touch held in the zone first, then the user taps elsewhere: the tap must still work. */
    @Test
    fun ghostInZoneFirstDoesNotFreezeTheRestOfTheScreen() {
        val t = SystemClock.uptimeMillis()
        inject(event(t, MotionEvent.ACTION_DOWN, listOf(inX to inY)))
        inject(event(t, pointerDown(1), listOf(inX to inY, outX to outY)))
        inject(event(t, MotionEvent.ACTION_MOVE, listOf(inX to inY, outX to outY + 40)))
        inject(event(t, pointerUp(1), listOf(inX to inY, outX to outY + 40)))
        inject(event(t, MotionEvent.ACTION_UP, listOf(inX to inY)))
        val got = settle()
        assertTrue("app received nothing while a ghost touch was held in the zone: $got", got.any { it.action == MotionEvent.ACTION_DOWN })
        assertTrue("app saw a multi-pointer gesture: $got", got.all { it.pointerCount == 1 })
    }

    /** User finger first, then a ghost touch appears in the zone: the app must not see a pinch. */
    @Test
    fun ghostInZoneDuringRealGestureDoesNotBecomeAPinch() {
        val t = SystemClock.uptimeMillis()
        inject(event(t, MotionEvent.ACTION_DOWN, listOf(outX to outY)))
        inject(event(t, pointerDown(1), listOf(outX to outY, inX to inY)))
        for (step in 1..5) inject(event(t, MotionEvent.ACTION_MOVE, listOf(outX to outY - step * 20, inX to inY + step * 20)))
        inject(event(t, pointerUp(1), listOf(outX to outY - 100, inX to inY + 100)))
        inject(event(t, MotionEvent.ACTION_UP, listOf(outX to outY - 100)))
        val got = settle()
        assertTrue("app received nothing: $got", got.isNotEmpty())
        assertTrue("ghost pointer leaked into the app (pinch/zoom): $got", got.all { it.pointerCount == 1 })
    }
}
