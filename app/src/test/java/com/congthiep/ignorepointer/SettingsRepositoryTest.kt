package com.congthiep.ignorepointer

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.congthiep.ignorepointer.data.SettingsRepository
import com.congthiep.ignorepointer.domain.model.AppScope
import com.congthiep.ignorepointer.domain.model.BlockZone
import com.congthiep.ignorepointer.domain.model.Profile
import com.congthiep.ignorepointer.domain.model.Settings
import com.congthiep.ignorepointer.domain.model.ZoneShape
import com.congthiep.ignorepointer.domain.model.ZoneStyle
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class SettingsRepositoryTest {
    private lateinit var scope: CoroutineScope
    private lateinit var file: File
    private lateinit var dataStore: androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>
    private lateinit var repo: SettingsRepository

    @Before
    fun setUp() {
        scope = CoroutineScope(Dispatchers.IO + Job())
        file = File.createTempFile("settings", ".preferences_pb").also { it.delete() }
        dataStore = PreferenceDataStoreFactory.create(scope = scope) { file }
        repo = SettingsRepository(dataStore)
    }

    @After
    fun tearDown() {
        scope.cancel()
        file.delete()
    }

    @Test
    fun roundTripsTwoProfiles() = runBlocking {
        val settings = Settings(
            masterEnabled = true,
            activeProfileId = "b",
            profiles = listOf(
                Profile("a", "A", zones = listOf(BlockZone("z1", "Z1", 0f, 0f, 0.5f, 0.5f, shape = ZoneShape.CIRCLE, style = ZoneStyle.BLUR, color = 0xFF1E88E5.toInt(), opacity = 0.6f))),
                Profile("b", "B", targetPackages = setOf("com.x"), mode = AppScope.ONLY_LISTED),
            ),
            fullScreenActive = true,
            handleY = 0.7f,
            fullLockTimeoutSec = 60,
            panicVolumeCombo = false,
        )
        repo.update { settings }
        assertEquals(settings, repo.settings.first())
    }

    @Test
    fun returnsDefaultsWhenEmptyOrCorrupt() = runBlocking {
        assertEquals(Settings(), repo.settings.first())
        dataStore.edit { it[stringPreferencesKey("settings_json")] = "{not json" }
        assertEquals(Settings(), repo.settings.first())
    }

    @Test
    fun corruptFileFallsBackToDefaultsInsteadOfThrowing() = runBlocking {
        val corrupt = File.createTempFile("corrupt", ".preferences_pb")
        corrupt.writeBytes(byteArrayOf(0x7f, 0x00, 0x13, 0x37, 0x42))
        val newScope = CoroutineScope(Dispatchers.IO + Job())
        try {
            val store = PreferenceDataStoreFactory.create(
                corruptionHandler = androidx.datastore.core.handlers.ReplaceFileCorruptionHandler { androidx.datastore.preferences.core.emptyPreferences() },
                scope = newScope,
            ) { corrupt }
            assertEquals(Settings(), SettingsRepository(store).settings.first())
        } finally {
            newScope.cancel()
            corrupt.delete()
        }
    }
}
