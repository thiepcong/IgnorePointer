package com.congthiep.ignorepointer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.congthiep.ignorepointer.R
import com.congthiep.ignorepointer.di.AppGraph
import com.congthiep.ignorepointer.domain.model.AppScope

@Composable
fun ProfileScreen(
    graph: AppGraph,
    profileId: String,
    onBack: () -> Unit,
    onChooseApps: () -> Unit,
    onEditZones: () -> Unit,
) {
    val settings = graph.collectSettings() ?: return
    val profile = settings.profiles.firstOrNull { it.id == profileId } ?: return
    val zones = profile.zones
    fun edit(transform: (com.congthiep.ignorepointer.domain.model.Profile) -> com.congthiep.ignorepointer.domain.model.Profile) =
        graph.updateSettings { it.updateProfile(profileId, transform) }

    Scaffold(topBar = { BackTopBar(stringResource(R.string.profile_title), onBack) }) { padding ->
        Column(
            Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = profile.name,
                onValueChange = { v -> edit { it.copy(name = v) } },
                label = { Text(stringResource(R.string.profile_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Text(stringResource(R.string.profile_scope), style = MaterialTheme.typography.titleSmall)
            AppScope.entries.forEach { scope ->
                Row(
                    Modifier.fillMaxWidth().selectable(
                        selected = profile.mode == scope,
                        role = Role.RadioButton,
                        onClick = { edit { it.copy(mode = scope) } },
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = profile.mode == scope, onClick = null)
                    Text(scopeLabel(scope), Modifier.padding(start = 8.dp))
                }
            }
            if (profile.mode != AppScope.ALL_APPS) {
                OutlinedButton(onClick = onChooseApps) {
                    Text(stringResource(R.string.profile_choose_apps, profile.targetPackages.size))
                }
            }

            Text(stringResource(R.string.profile_zones), style = MaterialTheme.typography.titleSmall)
            ZoneList(
                zones = zones,
                onToggle = { id, on ->
                    edit { p -> p.copy(zones = p.zones.map { if (it.id == id) it.copy(enabled = on) else it }) }
                },
                onDelete = { id -> edit { p -> p.copy(zones = p.zones.filter { it.id != id }) } },
            )
            Button(onClick = onEditZones) { Text(stringResource(R.string.home_draw_zones)) }

            if (settings.profiles.size > 1) {
                TextButton(onClick = {
                    graph.updateSettings { s ->
                        val remaining = s.profiles.filter { it.id != profileId }
                        s.copy(
                            profiles = remaining,
                            activeProfileId = if (s.activeProfileId == profileId) remaining.first().id else s.activeProfileId,
                        )
                    }
                    onBack()
                }) { Text(stringResource(R.string.profile_delete)) }
            }
        }
    }
}
