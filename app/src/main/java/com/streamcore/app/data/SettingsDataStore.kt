package com.streamcore.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class DefaultQuality(val label: String) {
    AUTO("Auto"),
    P1080("1080p"),
    P720("720p");

    companion object {
        fun fromLabel(value: String?): DefaultQuality =
            entries.firstOrNull {
                it.label.equals(value, ignoreCase = true) || it.name.equals(value, ignoreCase = true)
            } ?: AUTO
    }
}

enum class SeekStep(val seconds: Int) {
    TEN(10),
    FIFTEEN(15),
    THIRTY(30);

    val label: String
        get() = "${seconds}s"

    companion object {
        fun fromSeconds(value: Int?): SeekStep =
            entries.firstOrNull { it.seconds == value } ?: TEN
    }
}

data class AppSettings(
    val defaultQuality: DefaultQuality = DefaultQuality.AUTO,
    val seekStep: SeekStep = SeekStep.TEN,
    val subtitleFontSize: Float = 18f,
    val subtitleColor: String = "#FFFFFF",
    val activeAddonId: String = "",
)

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "streamcore_settings",
)

private val DEFAULT_QUALITY_KEY = stringPreferencesKey("default_quality")
private val SEEK_STEP_SECONDS_KEY = intPreferencesKey("seek_step_seconds")
private val SUBTITLE_FONT_SIZE_KEY = floatPreferencesKey("subtitle_font_size")
private val SUBTITLE_COLOR_KEY = stringPreferencesKey("subtitle_color")
private val ACTIVE_ADDON_ID_KEY = stringPreferencesKey("active_addon_id")

class SettingsDataStore(context: Context) {
    private val dataStore = context.applicationContext.settingsDataStore

    val settings: Flow<AppSettings> = dataStore.data.map { preferences ->
        AppSettings(
            defaultQuality = DefaultQuality.fromLabel(preferences[DEFAULT_QUALITY_KEY]),
            seekStep = SeekStep.fromSeconds(preferences[SEEK_STEP_SECONDS_KEY]),
            subtitleFontSize = (preferences[SUBTITLE_FONT_SIZE_KEY] ?: 18f).coerceIn(12f, 32f),
            subtitleColor = preferences[SUBTITLE_COLOR_KEY] ?: "#FFFFFF",
            activeAddonId = preferences[ACTIVE_ADDON_ID_KEY].orEmpty(),
        )
    }

    suspend fun setDefaultQuality(quality: DefaultQuality) {
        dataStore.edit { preferences ->
            preferences[DEFAULT_QUALITY_KEY] = quality.label
        }
    }

    suspend fun setSeekStep(step: SeekStep) {
        dataStore.edit { preferences ->
            preferences[SEEK_STEP_SECONDS_KEY] = step.seconds
        }
    }

    suspend fun setSubtitleFontSize(sizeSp: Float) {
        dataStore.edit { preferences ->
            preferences[SUBTITLE_FONT_SIZE_KEY] = sizeSp.coerceIn(12f, 32f)
        }
    }

    suspend fun setSubtitleColor(colorHex: String) {
        dataStore.edit { preferences ->
            preferences[SUBTITLE_COLOR_KEY] = colorHex
        }
    }

    suspend fun setActiveAddonId(addonId: String) {
        dataStore.edit { preferences ->
            preferences[ACTIVE_ADDON_ID_KEY] = addonId
        }
    }
}
