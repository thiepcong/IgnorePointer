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

    fun setServiceConnected(value: Boolean) {
        _serviceConnected.value = value
    }

    fun setEditing(value: Boolean) {
        _editing.value = value
    }
}
