package com.congthiep.ignorepointer.service

import android.accessibilityservice.AccessibilityService
import android.content.res.Configuration
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import com.congthiep.ignorepointer.IgnorePointerApp
import com.congthiep.ignorepointer.MainActivity
import com.congthiep.ignorepointer.di.AppGraph
import com.congthiep.ignorepointer.domain.model.BlockZone
import com.congthiep.ignorepointer.domain.model.Orientation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class PointerGuardService : AccessibilityService() {

    private data class RenderModel(val zones: List<BlockZone>, val showHandle: Boolean, val handleY: Float)

    private val graph: AppGraph get() = (application as IgnorePointerApp).graph

    private var scope: CoroutineScope? = null
    private var overlay: OverlayController? = null
    private val foregroundPackage = MutableStateFlow<String?>(null)
    private val orientation = MutableStateFlow(Orientation.PORTRAIT)

    private var volumeUpDown = false
    private var volumeDownDown = false
    private var panicJob: Job? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceInfo = serviceInfo?.apply { flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS }
        shutdown()
        val controller = OverlayController(this)
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        overlay = controller
        scope = newScope
        orientation.value = orientationOf(resources.configuration)

        val repo = graph.settingsRepository
        newScope.launch {
            combine(repo.settings, foregroundPackage, orientation, graph.guardState.editing) { s, pkg, o, editing ->
                val zones = if (editing) emptyList() else s.activeZones(pkg, o, packageName)
                RenderModel(zones, s.showUnlockButton, s.handleY)
            }.distinctUntilChanged().collect { model ->
                val handle = if (model.showHandle) HandleConfig(model.handleY, ::disableBlocking, ::saveHandlePosition) else null
                controller.render(model.zones, handle)
            }
        }
        // Full-screen lock auto-release.
        newScope.launch {
            repo.settings.map { if (it.fullLockActive) it.fullLockTimeoutSec else -1 }
                .distinctUntilChanged()
                .collectLatest { timeoutSec ->
                    if (timeoutSec > 0) {
                        delay(timeoutSec * 1000L)
                        repo.update { it.turnedOff() }
                    }
                }
        }
        graph.guardState.setServiceConnected(true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == SYSTEM_UI || pkg in imePackages()) return
        // Our own overlay windows also emit window-state events; only our activity counts as "foreground".
        if (pkg == packageName && event.className?.toString() != MainActivity::class.java.name) return
        foregroundPackage.value = pkg
    }

    override fun onInterrupt() = Unit

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        orientation.value = orientationOf(newConfig)
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val down = event.action == KeyEvent.ACTION_DOWN
        when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> volumeUpDown = down
            KeyEvent.KEYCODE_VOLUME_DOWN -> volumeDownDown = down
            else -> return false
        }
        if (volumeUpDown && volumeDownDown) {
            if (panicJob?.isActive != true) panicJob = scope?.launch { runPanic() }
        } else {
            panicJob?.cancel()
            panicJob = null
        }
        return false // never swallow keys
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        shutdown()
        graph.guardState.setServiceConnected(false)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        shutdown()
        graph.guardState.setServiceConnected(false)
        super.onDestroy()
    }

    private fun saveHandlePosition(yFraction: Float) {
        graph.updateSettings { it.copy(handleY = yFraction) }
    }

    private fun disableBlocking() {
        graph.updateSettings { it.turnedOff() }
    }

    private suspend fun runPanic() {
        delay(PANIC_HOLD_MS)
        val repo = graph.settingsRepository
        if (!repo.settings.first().panicVolumeCombo) return
        repo.update { it.turnedOff() }
        vibrate()
    }

    private fun vibrate() {
        getSystemService(Vibrator::class.java)
            ?.vibrate(VibrationEffect.createOneShot(VIBRATE_MS, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private fun shutdown() {
        panicJob = null
        volumeUpDown = false
        volumeDownDown = false
        overlay?.clear()
        overlay = null
        scope?.cancel()
        scope = null
    }

    private fun imePackages(): Set<String> =
        getSystemService(InputMethodManager::class.java)?.enabledInputMethodList?.mapTo(HashSet()) { it.packageName }
            ?: emptySet()

    private fun orientationOf(config: Configuration) =
        if (config.orientation == Configuration.ORIENTATION_LANDSCAPE) Orientation.LANDSCAPE else Orientation.PORTRAIT

    private companion object {
        const val SYSTEM_UI = "com.android.systemui"
        const val PANIC_HOLD_MS = 1500L
        const val VIBRATE_MS = 200L
    }
}
