package com.congthiep.ignorepointer.tile

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.congthiep.ignorepointer.IgnorePointerApp
import com.congthiep.ignorepointer.di.AppGraph
import com.congthiep.ignorepointer.domain.model.OffReason
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * One-tap on/off from quick settings. Zones are drawn above the shade too, so the tile is only reachable when no
 * zone covers the top edge and the tile itself; the right-edge handle and the volume keys are the always-on exits.
 */
class GuardTileService : TileService() {

    private val graph: AppGraph get() = (application as IgnorePointerApp).graph
    private var scope: CoroutineScope? = null

    override fun onStartListening() {
        super.onStartListening()
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        scope = newScope
        newScope.launch {
            combine(graph.settingsRepository.settings, graph.guardState.serviceConnected) { s, connected ->
                when {
                    !connected -> Tile.STATE_UNAVAILABLE
                    s.masterEnabled -> Tile.STATE_ACTIVE
                    else -> Tile.STATE_INACTIVE
                }
            }.collect { state ->
                qsTile?.let {
                    it.state = state
                    it.updateTile()
                }
            }
        }
    }

    override fun onStopListening() {
        scope?.cancel()
        scope = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        graph.appScope.launch {
            if (!graph.guardState.serviceConnected.first()) return@launch
            graph.settingsRepository.update { if (it.masterEnabled) it.turnedOff(OffReason.TILE) else it.copy(masterEnabled = true) }
        }
    }
}
