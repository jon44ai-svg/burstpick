package com.burstpick.camera.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Single DataStore instance per process, as the delegate requires. */
private val Context.burstSettingsStore: DataStore<Preferences> by preferencesDataStore(
    name = "burst_settings",
)

/**
 * Persistence for [BurstSettings] (plan.md §4.3: "Stored in
 * `DataStore<Preferences>` under the key `burst_settings` (JSON string)").
 *
 * The codec does the clamping and error handling, so this class only moves a
 * string in and out of DataStore. Reads never throw: a corrupt blob yields
 * defaults so the app cannot be bricked by a bad write.
 */
class SettingsRepository(private val context: Context) {

    private val key = stringPreferencesKey(SETTINGS_KEY)

    /**
     * Settings as they are currently stored, or defaults when absent/corrupt.
     */
    val settings: Flow<BurstSettings> = context.burstSettingsStore.data.map { prefs ->
        val raw = prefs[key]
        if (raw == null) {
            BurstSettings()
        } else {
            BurstSettingsCodec.decode(raw).settings ?: BurstSettings()
        }
    }

    /**
     * Writes settings. Persists the canonical encoding of the *clamped* value so
     * what is on disk always matches what the app acts on.
     */
    suspend fun save(settings: BurstSettings) {
        val canonical = BurstSettingsCodec.encode(settings.clamped())
        context.burstSettingsStore.edit { it[key] = canonical }
    }

    /**
     * Imports a user-supplied JSON blob (dev mode).
     *
     * Returns the decode result so the settings screen can show a readable error;
     * on failure the stored settings are left untouched, as M6 requires.
     */
    suspend fun importJson(raw: String): SettingsDecodeResult {
        val result = BurstSettingsCodec.decode(raw)
        result.settings?.let { save(it) }
        return result
    }

    /** Current settings serialised for export (dev mode). */
    suspend fun exportJson(): String {
        // `first()` is an extension on Flow, not a static call.
        val prefs = context.burstSettingsStore.data.first()
        val current = prefs[key]?.let { BurstSettingsCodec.decode(it).settings } ?: BurstSettings()
        return BurstSettingsCodec.encode(current)
    }

    companion object {
        const val SETTINGS_KEY = "burst_settings"
    }
}
