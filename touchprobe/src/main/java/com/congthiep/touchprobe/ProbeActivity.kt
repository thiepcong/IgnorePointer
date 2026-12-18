package com.congthiep.touchprobe

import android.app.Activity
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import java.util.concurrent.CopyOnWriteArrayList

/** Full-screen window that records every touch it receives (what the app "under" the overlay sees). */
class ProbeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(View(this))
        current = this
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        events += Recorded(ev.actionMasked, ev.pointerCount, ev.getRawX(0).toInt(), ev.getRawY(0).toInt())
        return true
    }

    data class Recorded(val action: Int, val pointerCount: Int, val x: Int, val y: Int)

    companion object {
        @Volatile var current: ProbeActivity? = null
        val events = CopyOnWriteArrayList<Recorded>()
    }
}
