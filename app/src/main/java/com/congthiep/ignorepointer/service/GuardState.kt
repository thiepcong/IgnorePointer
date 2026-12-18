package com.congthiep.ignorepointer.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Runtime (non-persisted) state shared between the accessibility service and the UI. */
class GuardState {
    private val _serviceConnected = MutableStateFlow(false)
    val serviceConnected: StateFlow<Boolean> = _serviceConnected.asStateFlow()

    private val _editing = MutableStateFlow(false)

    /** True while the zone editor is open; the live overlay is suppressed so the canvas is touchable. */
    val editing: StateFlow<Boolean> = _editing.asStateFlow()

    private val _appInForeground = MutableStateFlow(false)

    /** True while this app's activity is resumed; used for the "don't block this app" exemption. */
    val appInForeground: StateFlow<Boolean> = _appInForeground.asStateFlow()

    fun setAppInForeground(value: Boolean) {
        _appInForeground.value = value
    }

    fun setServiceConnected(value: Boolean) {
        _serviceConnected.value = value
    }

    fun setEditing(value: Boolean) {
        _editing.value = value
    }
}
