package com.congthiep.ignorepointer.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.congthiep.ignorepointer.R
import com.congthiep.ignorepointer.di.AppGraph
import com.congthiep.ignorepointer.domain.model.AppScope
import com.congthiep.ignorepointer.domain.model.BlockZone
import com.congthiep.ignorepointer.domain.model.Settings
import kotlin.math.roundToInt

/** Latest persisted settings, or null until the first DataStore read completes. */
@Composable
fun AppGraph.collectSettings(): Settings? {
    val state by settingsRepository.settings.collectAsState(initial = null)
    return state
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackTopBar(title: String, onBack: () -> Unit) {
    TopAppBar(
        title = { Text(title) },
        navigationIcon = {
            val description = stringResource(R.string.nav_back)
            TextButton(onClick = onBack, modifier = Modifier.semantics { contentDescription = description }) { Text("←") }
        },
    )
}

@Composable
fun scopeLabel(scope: AppScope): String = stringResource(
    when (scope) {
        AppScope.ALL_APPS -> R.string.scope_all_apps
        AppScope.ONLY_LISTED -> R.string.scope_only_listed
        AppScope.EXCEPT_LISTED -> R.string.scope_except_listed
    },
)

/** Zones as rows: enable switch, label with position/size in %, delete. */
@Composable
fun ZoneList(zones: List<BlockZone>, onToggle: (String, Boolean) -> Unit, onDelete: (String) -> Unit) {
    if (zones.isEmpty()) {
        Text(stringResource(R.string.profile_no_zones), style = MaterialTheme.typography.bodySmall)
        return
    }
    Column {
        zones.forEach { zone ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = zone.enabled, onCheckedChange = { onToggle(zone.id, it) })
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(zone.label)
                    Text(zoneSummary(zone), style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { onDelete(zone.id) }) { Text(stringResource(R.string.action_delete)) }
            }
        }
    }
}

@Composable
fun zoneSummary(zone: BlockZone): String = stringResource(
    R.string.zone_summary,
    (zone.left * 100).roundToInt(),
    (zone.top * 100).roundToInt(),
    ((zone.right - zone.left) * 100).roundToInt(),
    ((zone.bottom - zone.top) * 100).roundToInt(),
)
