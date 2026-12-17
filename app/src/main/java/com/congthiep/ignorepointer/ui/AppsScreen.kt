package com.congthiep.ignorepointer.ui

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.congthiep.ignorepointer.R
import com.congthiep.ignorepointer.di.AppGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class AppEntry(val pkg: String, val label: String)

@Composable
fun AppsScreen(graph: AppGraph, profileId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = graph.collectSettings() ?: return
    val selected = settings.profiles.firstOrNull { it.id == profileId }?.targetPackages ?: emptySet()
    var apps by remember { mutableStateOf<List<AppEntry>>(emptyList()) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { loadLaunchableApps(context.packageManager, context.packageName) }
    }
    val shown = apps.filter { query.isBlank() || it.label.contains(query, ignoreCase = true) || it.pkg.contains(query, ignoreCase = true) }

    Scaffold(topBar = { BackTopBar(stringResource(R.string.apps_title), onBack) }) { padding ->
        LazyColumn(Modifier.padding(padding).padding(horizontal = 16.dp)) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.apps_search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            items(shown, key = { it.pkg }) { app ->
                val checked = app.pkg in selected
                val toggle = { on: Boolean ->
                    graph.updateSettings { s ->
                        s.updateProfile(profileId) {
                            it.copy(targetPackages = if (on) it.targetPackages + app.pkg else it.targetPackages - app.pkg)
                        }
                    }
                    Unit
                }
                Row(
                    Modifier.fillMaxWidth().clickable { toggle(!checked) }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = checked, onCheckedChange = null)
                    Text(app.label, Modifier.padding(start = 12.dp))
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
private fun loadLaunchableApps(pm: PackageManager, ownPackage: String): List<AppEntry> {
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
    } else {
        pm.queryIntentActivities(intent, 0)
    }
    return resolved
        .map { AppEntry(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
        .filter { it.pkg != ownPackage }
        .distinctBy { it.pkg }
        .sortedBy { it.label.lowercase() }
}
