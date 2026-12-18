package com.congthiep.ignorepointer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.congthiep.ignorepointer.ui.AppNav
import com.congthiep.ignorepointer.ui.IgnorePointerTheme

class MainActivity : ComponentActivity() {
    private val graph get() = (application as IgnorePointerApp).graph

    override fun onResume() {
        super.onResume()
        graph.guardState.setAppInForeground(true)
    }

    override fun onPause() {
        graph.guardState.setAppInForeground(false)
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            IgnorePointerTheme { AppNav(graph) }
        }
    }
}
