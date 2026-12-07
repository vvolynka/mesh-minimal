package ru.mesh.minimal.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "mesh_settings")

class AppPreferences(private val context: Context) {

    val themeMode: Flow<ThemeMode> = context.settingsDataStore.data.map { prefs ->
        ThemeMode.fromKey(prefs[THEME_MODE])
    }

    val llmSettings: Flow<LlmSettings> = context.settingsDataStore.data.map { prefs ->
        LlmSettings(
            apiKey = prefs[LLM_API_KEY].orEmpty(),
            baseUrl = prefs[LLM_BASE_URL]?.takeIf { it.isNotBlank() }
                ?: LlmSettings().baseUrl,
            model = prefs[LLM_MODEL]?.takeIf { it.isNotBlank() }
                ?: LlmSettings().model,
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { prefs ->
            prefs[THEME_MODE] = mode.key
        }
    }

    suspend fun setLlmSettings(settings: LlmSettings) {
        context.settingsDataStore.edit { prefs ->
            prefs[LLM_API_KEY] = settings.apiKey.trim()
            prefs[LLM_BASE_URL] = settings.baseUrl.trim()
            prefs[LLM_MODEL] = settings.model.trim()
        }
    }

    private companion object {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LLM_API_KEY = stringPreferencesKey("llm_api_key")
        val LLM_BASE_URL = stringPreferencesKey("llm_base_url")
        val LLM_MODEL = stringPreferencesKey("llm_model")
    }
}
