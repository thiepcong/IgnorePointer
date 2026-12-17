package com.congthiep.ignorepointer

import android.app.Application
import com.congthiep.ignorepointer.di.AppGraph

class IgnorePointerApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
    }
}
