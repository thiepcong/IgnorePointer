package com.congthiep.ignorepointer.di

import android.content.Context
import com.congthiep.ignorepointer.data.SettingsRepository
import com.congthiep.ignorepointer.data.settingsDataStore
import com.congthiep.ignorepointer.domain.model.Settings
import com.congthiep.ignorepointer.service.GuardState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Manual dependency graph; one instance per process, shared by UI, service and tile. */
class AppGraph(context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settingsRepository = SettingsRepository(context.applicationContext.settingsDataStore)
    val guardState = GuardState()

    fun updateSettings(transform: (Settings) -> Settings): Job =
        appScope.launch { settingsRepository.update(transform) }
}
