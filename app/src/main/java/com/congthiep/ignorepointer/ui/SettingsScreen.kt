package com.congthiep.ignorepointer.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.congthiep.ignorepointer.R
import com.congthiep.ignorepointer.di.AppGraph
import com.congthiep.ignorepointer.domain.model.Settings

private val TIMEOUTS = listOf(0, 60, 300, 900)

@Composable
fun SettingsScreen(graph: AppGraph, onBack: () -> Unit) {
    val settings = graph.collectSettings() ?: return
    Scaffold(topBar = { BackTopBar(stringResource(R.string.settings_title), onBack) }) { padding ->
        Column(
            Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Section(stringResource(R.string.settings_section_scope)) {
                SwitchRow(
                    title = stringResource(R.string.settings_lock_screen),
                    description = stringResource(R.string.settings_lock_screen_desc),
                    checked = settings.blockOnLockScreen,
                    onChange = { on -> graph.updateSettings { it.copy(blockOnLockScreen = on) } },
                )
                SwitchRow(
                    title = stringResource(R.string.settings_exempt_self),
                    description = stringResource(R.string.settings_exempt_self_desc),
                    checked = settings.exemptOwnApp,
                    onChange = { on -> graph.updateSettings { it.copy(exemptOwnApp = on) } },
                )
            }

            Section(stringResource(R.string.settings_section_exits)) {
                Text(stringResource(R.string.settings_exits_hint), style = MaterialTheme.typography.bodySmall)
                SwitchRow(
                    title = stringResource(R.string.settings_unlock_button),
                    description = stringResource(R.string.settings_unlock_button_desc) +
                        if (settings.panicVolumeCombo) "" else "\n" + stringResource(R.string.settings_unlock_forced),
                    // The service forces the handle on when the volume combo is off; the switch shows the same.
                    checked = settings.showUnlockButton || !settings.panicVolumeCombo,
                    enabled = settings.panicVolumeCombo,
                    onChange = { on -> graph.updateSettings { it.copy(showUnlockButton = on) } },
                )
                SwitchRow(
                    title = stringResource(R.string.settings_panic),
                    description = stringResource(R.string.settings_panic_desc),
                    checked = settings.panicVolumeCombo,
                    onChange = { on -> graph.updateSettings { it.copy(panicVolumeCombo = on) } },
                )
                HorizontalDivider()
                Text(stringResource(R.string.settings_timeout), style = MaterialTheme.typography.titleSmall)
                TIMEOUTS.forEach { sec ->
                    Row(
                        Modifier.fillMaxWidth().selectable(
                            selected = settings.fullLockTimeoutSec == sec,
                            role = Role.RadioButton,
                            onClick = { graph.updateSettings { it.copy(fullLockTimeoutSec = sec) } },
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = settings.fullLockTimeoutSec == sec, onClick = null)
                        Text(
                            if (sec == 0) stringResource(R.string.settings_timeout_never) else stringResource(R.string.settings_timeout_seconds, sec),
                            Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }

            Section(stringResource(R.string.settings_section_stability)) {
                BatteryOptimizationRow()
            }

            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = { graph.updateSettings { it.withDefaultOptions() } },
            ) { Text(stringResource(R.string.settings_reset_defaults)) }
            Text(stringResource(R.string.settings_reset_defaults_desc), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Restores every option on this screen; zones, profiles and the on/off state are kept. */
private fun Settings.withDefaultOptions(): Settings {
    val d = Settings()
    return copy(
        blockOnLockScreen = d.blockOnLockScreen,
        exemptOwnApp = d.exemptOwnApp,
        showUnlockButton = d.showUnlockButton,
        panicVolumeCombo = d.panicVolumeCombo,
        fullLockTimeoutSec = d.fullLockTimeoutSec,
    )
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun SwitchRow(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title)
            Text(description, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

/**
 * Old or aggressive ROMs may kill background processes despite the accessibility binding; exempting the app from
 * battery optimization keeps the blocking service alive.
 */
@Composable
private fun BatteryOptimizationRow() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val power = remember { context.getSystemService(PowerManager::class.java) }
    var exempt by remember { mutableStateOf(power.isIgnoringBatteryOptimizations(context.packageName)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) exempt = power.isIgnoringBatteryOptimizations(context.packageName)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(stringResource(R.string.settings_battery))
            Text(
                stringResource(if (exempt) R.string.settings_battery_ok else R.string.settings_battery_desc),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (!exempt) {
            @SuppressLint("BatteryLife")
            val request = Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
            TextButton(onClick = { context.startActivity(request) }) { Text(stringResource(R.string.settings_battery_action)) }
        }
    }
}
