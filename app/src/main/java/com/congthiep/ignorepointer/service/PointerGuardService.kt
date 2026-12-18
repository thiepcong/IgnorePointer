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
import java.io.FileDescriptor
import java.io.PrintWriter
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
import com.congthiep.ignorepointer.IgnorePointerApp
import com.congthiep.ignorepointer.di.AppGraph
import com.congthiep.ignorepointer.domain.model.BlockZone
import com.congthiep.ignorepointer.domain.model.OffReason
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
        val blurEnabled: Boolean,
        val retry: Int,
    )

    /** Non-settings inputs of a render. */
    private data class Environment(
        val foregroundPackage: String?,
        val display: DisplaySize,
        val screenLocked: Boolean,
        val blurEnabled: Boolean,
        val retry: Int,
    )

    private val graph: AppGraph get() = (application as IgnorePointerApp).graph

    private var scope: CoroutineScope? = null
    private var overlay: OverlayController? = null
    private val foregroundPackage = MutableStateFlow<String?>(null)

    /** Current display size and rotation (updated on rotation / display change). */
    private val display = MutableStateFlow(DisplaySize(0, 0))
    private val blurEnabled = MutableStateFlow(false)
    private var removeBlurListener: (() -> Unit)? = null

    /** Bumped to force another render after a window operation failed (with backoff). */
    private val retryTick = MutableStateFlow(0)
    private var retryJob: Job? = null
    private var lastRender = "none"
    private var lastInputs = "none"
    private var retryDelayMs = RETRY_MIN_MS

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
            // A key-up can be lost while the screen turns off; never carry a "held" volume key across it.
            if (intent.action == Intent.ACTION_SCREEN_OFF) resetPanicKeys()
            if (intent.action == Intent.ACTION_SCREEN_ON) refreshImePackages()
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
        refreshImePackages()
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

        blurEnabled.value = controller.blurSupported()
        removeBlurListener = controller.addBlurListener { blurEnabled.value = it }

        val repo = graph.settingsRepository
        // A full-screen block is temporary: never carry it across a reboot or a service restart.
        newScope.launch { repo.update { if (it.fullScreenActive) it.copy(fullScreenActive = false) else it } }

        val environment = combine(foregroundPackage, display, screenLocked, blurEnabled, retryTick) { pkg, d, locked, blur, retry ->
            Environment(pkg, d, locked, blur, retry)
        }
        val guard = graph.guardState
        newScope.launch {
            combine(repo.settings, environment, guard.editing, guard.appInForeground) { s, env, editing, ownAppVisible ->
                lastInputs = "master=${s.masterEnabled} lastOff=${s.lastOff} full=${s.fullScreenActive} zones=${s.activeProfile?.zones?.size} " +
                    "editing=$editing locked=${env.screenLocked} ownAppVisible=$ownAppVisible pkg=${env.foregroundPackage}"
                val hidden = editing || (env.screenLocked && !s.blockOnLockScreen) || env.display.width == 0
                val zones = if (hidden) emptyList() else s.activeZones(env.foregroundPackage, ownAppVisible)
                // Never let every exit be switched off at once: without the volume combo the handle is forced on.
                val showHandle = s.showUnlockButton || !s.panicVolumeCombo
                RenderModel(zones, showHandle, s.handleY, env.display, env.blurEnabled, env.retry)
            }.distinctUntilChanged().collect { model ->
                lastRender = "zones=${model.zones.map { it.id }} handle=${model.showHandle}"
                val handle = if (model.showHandle) HandleConfig(model.handleY, ::disableBlocking, ::saveHandlePosition) else null
                if (controller.render(model.zones, handle, model.display)) {
                    retryDelayMs = RETRY_MIN_MS
                } else {
                    scheduleRetry()
                }
            }
        }
        // Full-screen lock auto-release.
        newScope.launch {
            // Wall-clock deadline, re-checked in short steps: coroutine delays pause in deep sleep, and a service
            // restart must not restart the countdown.
            repo.settings.map { it.fullLockDeadline }
                .distinctUntilChanged()
                .collectLatest { deadline ->
                    if (deadline == null) return@collectLatest
                    while (true) {
                        val remaining = deadline - System.currentTimeMillis()
                        if (remaining <= 0) {
                            repo.update { if (it.fullLockDeadline == deadline) it.turnedOff(OffReason.TIMEOUT) else it }
                            break
                        }
                        delay(minOf(remaining, DEADLINE_CHECK_MS))
                    }
                }
        }
        graph.guardState.setServiceConnected(true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        // Fallback for a missed USER_PRESENT: a window change after unlocking clears the flag. It only ever clears:
        // events fired during the keyguard's exit animation still report "locked" and must not re-hide the zones.
        if (screenLocked.value && !isKeyguardLocked()) screenLocked.value = false
        val pkg = event.packageName?.toString() ?: return
        if (pkg == SYSTEM_UI || pkg in imePackages) return
        // Own windows (overlays, blur dialogs, our activity) are ignored: the own-app exemption comes from the
        // activity lifecycle (GuardState.appInForeground), which is not subject to event loss or restarts.
        if (pkg == packageName) return
        foregroundPackage.value = pkg
    }

    override fun onInterrupt() = Unit

    /** `adb shell dumpsys activity service com.congthiep.ignorepointer/.service.PointerGuardService` */
    override fun dump(fd: FileDescriptor?, writer: PrintWriter, args: Array<out String>?) {
        writer.println("connected=${scope != null} screenLocked=${screenLocked.value} keyguardNow=${isKeyguardLocked()}")
        writer.println("editing=${graph.guardState.editing.value} appInForeground=${graph.guardState.appInForeground.value}")
        writer.println("foregroundPackage=${foregroundPackage.value} display=${display.value} blur=${blurEnabled.value}")
        writer.println("lastInputs=$lastInputs")
        writer.println("lastRender=$lastRender retryTick=${retryTick.value}")
    }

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
        graph.updateSettings { it.turnedOff(OffReason.HANDLE) }
    }

    private suspend fun runPanic() {
        delay(PANIC_HOLD_MS)
        val repo = graph.settingsRepository
        if (!repo.settings.first().panicVolumeCombo) return
        repo.update { it.turnedOff(OffReason.VOLUME_KEYS) }
        vibrate()
    }

    private fun vibrate() {
        getSystemService(Vibrator::class.java)
            ?.vibrate(VibrationEffect.createOneShot(VIBRATE_MS, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private fun scheduleRetry() {
        if (retryJob?.isActive == true) return
        val wait = retryDelayMs
        retryDelayMs = (retryDelayMs * 2).coerceAtMost(RETRY_MAX_MS)
        retryJob = scope?.launch {
            delay(wait)
            retryTick.value++
        }
    }

    private fun resetPanicKeys() {
        volumeUpDown = false
        volumeDownDown = false
        panicJob?.cancel()
        panicJob = null
    }

    private fun shutdown() {
        removeBlurListener?.invoke()
        removeBlurListener = null
        retryJob = null
        retryDelayMs = RETRY_MIN_MS
        if (screenReceiverRegistered) {
            unregisterReceiver(screenReceiver)
            screenReceiverRegistered = false
        }
        getSystemService(DisplayManager::class.java)?.unregisterDisplayListener(displayListener)
        resetPanicKeys()
        overlay?.clear()
        overlay = null
        scope?.cancel()
        scope = null
    }

    /** Enabled keyboards; refreshed on connect and on every screen-on (keyboards change rarely). */
    private var imePackages: Set<String> = emptySet()

    private fun refreshImePackages() {
        imePackages = getSystemService(InputMethodManager::class.java)?.enabledInputMethodList
            ?.mapTo(HashSet()) { it.packageName } ?: emptySet()
    }

    private companion object {
        const val SYSTEM_UI = "com.android.systemui"
        const val PANIC_HOLD_MS = 1500L
        const val DEADLINE_CHECK_MS = 5_000L
        const val RETRY_MIN_MS = 250L
        const val RETRY_MAX_MS = 5_000L
        const val VIBRATE_MS = 200L
    }
}
