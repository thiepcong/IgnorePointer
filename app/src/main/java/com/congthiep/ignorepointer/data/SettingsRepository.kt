package com.congthiep.ignorepointer.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.congthiep.ignorepointer.domain.model.Settings
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

// A corrupted file (e.g. power loss mid-write) is replaced with empty prefs instead of crashing the service forever.
val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ignore_pointer",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

class SettingsRepository(private val dataStore: DataStore<Preferences>) {

    /** Read errors fall back to defaults (blocking off) rather than killing the collectors. */
    val settings: Flow<Settings> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { decode(it[KEY]) }

    suspend fun update(transform: (Settings) -> Settings) {
        dataStore.edit { prefs ->
            prefs[KEY] = json.encodeToString(transform(decode(prefs[KEY])))
        }
    }

    private fun decode(raw: String?): Settings {
        if (raw == null) return Settings()
        return try {
            json.decodeFromString<Settings>(raw)
        } catch (_: SerializationException) {
            Settings()
        } catch (_: IllegalArgumentException) {
            Settings()
        }
    }

    private companion object {
        val KEY = stringPreferencesKey("settings_json")
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}
