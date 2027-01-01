package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.ayeconetDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ayeconet_preferences"
)

class PreferencesRepository(private val context: Context) {

    val darkThemeEnabled: Flow<Boolean> = context.applicationContext.ayeconetDataStore.data
        .map { prefs -> prefs[KEY_DARK_THEME] ?: true }

    val readReceiptsEnabled: Flow<Boolean> = context.applicationContext.ayeconetDataStore.data
        .map { prefs -> prefs[KEY_READ_RECEIPTS] ?: true }

    suspend fun setDarkThemeEnabled(enabled: Boolean) {
        context.applicationContext.ayeconetDataStore.edit { prefs ->
            prefs[KEY_DARK_THEME] = enabled
        }
    }

    suspend fun setReadReceiptsEnabled(enabled: Boolean) {
        context.applicationContext.ayeconetDataStore.edit { prefs ->
            prefs[KEY_READ_RECEIPTS] = enabled
        }
    }

    companion object {
        private val KEY_DARK_THEME = booleanPreferencesKey("dark_theme_enabled")
        private val KEY_READ_RECEIPTS = booleanPreferencesKey("read_receipts_enabled")
    }
}
