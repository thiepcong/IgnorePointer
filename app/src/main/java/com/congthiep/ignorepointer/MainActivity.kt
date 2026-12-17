package com.congthiep.ignorepointer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.congthiep.ignorepointer.ui.AppNav
import com.congthiep.ignorepointer.ui.IgnorePointerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val graph = (application as IgnorePointerApp).graph
        setContent {
            IgnorePointerTheme { AppNav(graph) }
        }
    }
}
