package com.congthiep.ignorepointer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.congthiep.ignorepointer.R
import com.congthiep.ignorepointer.di.AppGraph

private val TIMEOUTS = listOf(0, 60, 300, 900)

@Composable
fun SettingsScreen(graph: AppGraph, onBack: () -> Unit) {
    val settings = graph.collectSettings() ?: return
    Scaffold(topBar = { BackTopBar(stringResource(R.string.settings_title), onBack) }) { padding ->
        Column(
            Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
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
                        if (sec == 0) stringResource(R.string.settings_timeout_never)
                        else stringResource(R.string.settings_timeout_seconds, sec),
                        Modifier.padding(start = 8.dp),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_unlock_button))
                    Text(stringResource(R.string.settings_unlock_button_desc), style = MaterialTheme.typography.bodySmall)
                    if (!settings.panicVolumeCombo) {
                        Text(stringResource(R.string.settings_unlock_forced), style = MaterialTheme.typography.bodySmall)
                    }
                }
                // The service forces the handle on when the volume combo is off; the switch shows the same.
                Switch(
                    checked = settings.showUnlockButton || !settings.panicVolumeCombo,
                    enabled = settings.panicVolumeCombo,
                    onCheckedChange = { on -> graph.updateSettings { it.copy(showUnlockButton = on) } },
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_exempt_self))
                    Text(stringResource(R.string.settings_exempt_self_desc), style = MaterialTheme.typography.bodySmall)
                }
                Switch(settings.exemptOwnApp, { on -> graph.updateSettings { it.copy(exemptOwnApp = on) } })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_panic))
                    Text(stringResource(R.string.settings_panic_desc), style = MaterialTheme.typography.bodySmall)
                }
                Switch(settings.panicVolumeCombo, { on -> graph.updateSettings { it.copy(panicVolumeCombo = on) } })
            }
        }
    }
}
