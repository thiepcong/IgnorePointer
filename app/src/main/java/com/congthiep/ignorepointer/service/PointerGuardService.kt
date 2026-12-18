package com.congthiep.ignorepointer.service

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Display
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
import com.congthiep.ignorepointer.IgnorePointerApp
import com.congthiep.ignorepointer.MainActivity
import com.congthiep.ignorepointer.di.AppGraph
import com.congthiep.ignorepointer.domain.model.BlockZone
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

    private data class RenderModel(
        val zones: List<BlockZone>,
        val showHandle: Boolean,
        val handleY: Float,
        val display: DisplaySize,
    )

    private val graph: AppGraph get() = (application as IgnorePointerApp).graph

    private var scope: CoroutineScope? = null
    private var overlay: OverlayController? = null
    private val foregroundPackage = MutableStateFlow<String?>(null)

    /** Current display size; also the source of truth for orientation (updated on rotation / display change). */
    private val display = MutableStateFlow(DisplaySize(0, 0))
    /**
     * True while the screen is off or the keyguard is showing. Accessibility overlays are drawn above the lock
     * screen, so zones must never be shown there: a zone over the PIN pad would lock the user out.
     */
    private val screenLocked = MutableStateFlow(false)
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screenLocked.value = when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> true
                Intent.ACTION_USER_PRESENT -> false
                else -> isKeyguardLocked()
            }
        }
    }
    private var screenReceiverRegistered = false

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) refreshDisplay()
        }
    }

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
        refreshDisplay()
        screenLocked.value = isKeyguardLocked()
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            },
            // USER_PRESENT is sent by SystemUI (not the system uid), so a not-exported receiver never gets it.
            // All three actions are protected broadcasts: other apps cannot send them.
            ContextCompat.RECEIVER_EXPORTED,
        )
        screenReceiverRegistered = true
        getSystemService(DisplayManager::class.java)?.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))

        val repo = graph.settingsRepository
        newScope.launch {
            combine(repo.settings, foregroundPackage, display, graph.guardState.editing, screenLocked) { s, pkg, d, editing, locked ->
                val hidden = editing || locked || d.width == 0
                val zones = if (hidden) emptyList() else s.activeZones(pkg, packageName)
                RenderModel(zones, s.showUnlockButton, s.handleY, d)
            }.distinctUntilChanged().collect { model ->
                val handle = if (model.showHandle) HandleConfig(model.handleY, ::disableBlocking, ::saveHandlePosition) else null
                controller.render(model.zones, handle, model.display)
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
        // Fallback for missed screen broadcasts: any window change re-reads the keyguard state.
        screenLocked.value = isKeyguardLocked()
        val pkg = event.packageName?.toString() ?: return
        if (pkg == SYSTEM_UI || pkg in imePackages()) return
        // Our own overlay windows also emit window-state events; only our activity counts as "foreground".
        if (pkg == packageName && event.className?.toString() != MainActivity::class.java.name) return
        foregroundPackage.value = pkg
    }

    override fun onInterrupt() = Unit

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refreshDisplay()
    }

    private fun isKeyguardLocked(): Boolean =
        getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true ||
            getSystemService(PowerManager::class.java)?.isInteractive == false

    private fun refreshDisplay() {
        overlay?.let { display.value = it.displaySize() }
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

    override fun onUnbind(intent: Intent?): Boolean {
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
        if (screenReceiverRegistered) {
            unregisterReceiver(screenReceiver)
            screenReceiverRegistered = false
        }
        getSystemService(DisplayManager::class.java)?.unregisterDisplayListener(displayListener)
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

    private companion object {
        const val SYSTEM_UI = "com.android.systemui"
        const val PANIC_HOLD_MS = 1500L
        const val VIBRATE_MS = 200L
    }
}
