package com.congthiep.ignorepointer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.congthiep.ignorepointer.R
import com.congthiep.ignorepointer.di.AppGraph
import com.congthiep.ignorepointer.domain.model.Orientation
import com.congthiep.ignorepointer.domain.model.Profile
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    graph: AppGraph,
    onOpenProfile: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onEditZones: (String, Orientation) -> Unit,
) {
    val settings = graph.collectSettings() ?: return
    val active = settings.activeProfile
    val zones = active?.portraitZones.orEmpty()
    var confirmFull by remember { mutableStateOf(false) }
    val newProfileName = stringResource(R.string.home_new_profile_name, settings.profiles.size + 1)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.home_title)) },
                actions = { TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.home_settings)) } },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = if (settings.masterEnabled) {
                        CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                    } else {
                        CardDefaults.cardColors()
                    },
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.home_master), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(
                                    when {
                                        settings.fullLockActive -> R.string.home_status_full
                                        settings.masterEnabled -> R.string.home_status_on
                                        else -> R.string.home_status_off
                                    },
                                ),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Switch(
                            checked = settings.masterEnabled,
                            onCheckedChange = { on -> graph.updateSettings { if (on) it.copy(masterEnabled = true) else it.turnedOff() } },
                        )
                    }
                }
            }
            if (settings.masterEnabled && settings.exemptOwnApp) {
                item { Text(stringResource(R.string.home_exempt_hint), style = MaterialTheme.typography.bodySmall) }
            }

            item {
                Text(stringResource(R.string.home_zones_title), style = MaterialTheme.typography.titleMedium)
            }
            item {
                if (active == null) return@item
                ZoneList(
                    zones = zones,
                    onToggle = { id, on ->
                        graph.updateSettings { s ->
                            s.updateProfile(active.id) { p ->
                                p.copy(portraitZones = p.portraitZones.map { if (it.id == id) it.copy(enabled = on) else it })
                            }
                        }
                    },
                    onDelete = { id ->
                        graph.updateSettings { s ->
                            s.updateProfile(active.id) { p -> p.copy(portraitZones = p.portraitZones.filter { it.id != id }) }
                        }
                    },
                )
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = active != null,
                        onClick = { active?.let { onEditZones(it.id, Orientation.PORTRAIT) } },
                    ) { Text(stringResource(R.string.home_draw_zones)) }
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = active != null,
                        onClick = { active?.let { onEditZones(it.id, Orientation.LANDSCAPE) } },
                    ) { Text(stringResource(R.string.home_draw_zones_landscape)) }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            if (settings.fullLockActive) {
                                graph.updateSettings { it.copy(fullScreenActive = false) }
                            } else {
                                confirmFull = true
                            }
                        },
                    ) {
                        Text(stringResource(if (settings.fullLockActive) R.string.home_unblock_full else R.string.home_block_full))
                    }
                    Text(stringResource(R.string.home_full_hint), style = MaterialTheme.typography.bodySmall)
                }
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.home_profiles), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        val id = UUID.randomUUID().toString()
                        graph.updateSettings { it.copy(profiles = it.profiles + Profile(id = id, name = newProfileName)) }
                        onOpenProfile(id)
                    }) { Text("+ " + stringResource(R.string.home_add_profile)) }
                }
            }
            items(settings.profiles, key = { it.id }) { profile ->
                Card(Modifier.fillMaxWidth().clickable { onOpenProfile(profile.id) }) {
                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = profile.id == active?.id,
                            onClick = { graph.updateSettings { it.copy(activeProfileId = profile.id) } },
                        )
                        Column(Modifier.weight(1f)) {
                            Text(profile.name, style = MaterialTheme.typography.titleSmall)
                            Text(scopeLabel(profile.mode), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }

    if (confirmFull) {
        AlertDialog(
            onDismissRequest = { confirmFull = false },
            title = { Text(stringResource(R.string.home_confirm_full_title)) },
            text = { Text(stringResource(R.string.home_confirm_full_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmFull = false
                    graph.updateSettings { it.copy(masterEnabled = true, fullScreenActive = true) }
                }) { Text(stringResource(R.string.home_block_full)) }
            },
            dismissButton = { TextButton(onClick = { confirmFull = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}
