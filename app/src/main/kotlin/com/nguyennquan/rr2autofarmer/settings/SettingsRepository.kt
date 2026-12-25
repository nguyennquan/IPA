package com.nguyennquan.rr2autofarmer.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.store: DataStore<Preferences> by preferencesDataStore("farm", ReplaceFileCorruptionHandler { emptyPreferences() })

/** Cấu hình của người dùng. File hỏng hoặc không đọc được thì về mặc định an toàn (Dry Run). */
class SettingsRepository(private val context: Context) {
    private val farm = stringPreferencesKey("settings")
    private val profile = stringPreferencesKey("calibration_profile")

    private val data = context.store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }

    val settings: Flow<FarmSettings> = data.map { SettingsCodec.decodeOrDefault(it[farm]) }.distinctUntilChanged()
    val activeProfile: Flow<String?> = data.map { it[profile] }.distinctUntilChanged()

    suspend fun current(): FarmSettings = settings.first()

    suspend fun update(change: (FarmSettings) -> FarmSettings) {
        context.store.edit { it[farm] = SettingsCodec.encode(change(SettingsCodec.decodeOrDefault(it[farm])).sanitized()) }
    }

    suspend fun selectProfile(id: String?) {
        context.store.edit { if (id == null) it.remove(profile) else it[profile] = id }
    }
}
