package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.remote.GeminiModelInfo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "techradar_settings"
)

enum class ThemeMode(val label: String) {
    SYSTEM("Системная"),
    DARK("Тёмная"),
    LIGHT("Светлая")
}

enum class SyncMode(val label: String, val subtitle: String) {
    AUTO("Авто", "Grounding → RSS фолбэк"),
    GROUNDING_ONLY("Grounding", "Поиск через Gemini Search"),
    RSS_HYBRID("RSS + ИИ", "Локальный RSS + фильтр ИИ")
}

data class AppSettings(
    val apiKey: String = "",
    val selectedModelId: String = DEFAULT_MODEL_ID,
    val syncMode: SyncMode = SyncMode.AUTO,
    val allowAiSubcategories: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val cachedModels: List<GeminiModelInfo> = defaultFallbackModels,
    val searchHistory: List<String> = emptyList(),
    val notificationsEnabled: Boolean = false,
    val notificationIntervalDays: Int = 1,
    val autoSyncWifiEnabled: Boolean = false,
    val autoSyncIntervalDays: Int = 3
) {
    companion object {
        const val DEFAULT_MODEL_ID = "gemini-3.1-flash-lite"

        val defaultFallbackModels: List<GeminiModelInfo> = listOf(
            GeminiModelInfo(
                id = "gemini-3.1-flash-lite",
                displayName = "Gemini 3.1 Flash-Lite",
                description = "Базовая модель по умолчанию: контекст 1M, Structured Outputs и Search Grounding",
                inputTokenLimit = 1_048_576,
                outputTokenLimit = 65_536,
                isRecommended = true
            ),
            GeminiModelInfo(
                id = "gemini-3.5-flash-lite",
                displayName = "Gemini 3.5 Flash-Lite",
                description = "Быстрая экономичная модель нового поколения",
                inputTokenLimit = 1_048_576,
                outputTokenLimit = 65_536,
                isRecommended = true
            ),
            GeminiModelInfo(
                id = "gemini-4-hydrogen",
                displayName = "Gemini 4 Hydrogen",
                description = "Модель серии Gemini 4 для анализа и суммаризации",
                inputTokenLimit = 1_048_576,
                outputTokenLimit = 65_536,
                isRecommended = true
            )
        )
    }
}

class SettingsRepository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }

    private object Keys {
        val ENCRYPTED_API_KEY = stringPreferencesKey("encrypted_gemini_api_key")
        val SELECTED_MODEL_ID = stringPreferencesKey("selected_model_id")
        val SYNC_MODE = stringPreferencesKey("sync_mode")
        val ALLOW_AI_SUBCATEGORIES = booleanPreferencesKey("allow_ai_subcategories")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val CACHED_MODELS_JSON = stringPreferencesKey("cached_models_json")
        val SEARCH_HISTORY_JSON = stringPreferencesKey("search_history_json")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val NOTIFICATION_INTERVAL_DAYS = intPreferencesKey("notification_interval_days")
        val AUTO_SYNC_WIFI_ENABLED = booleanPreferencesKey("auto_sync_wifi_enabled")
        val AUTO_SYNC_INTERVAL_DAYS = intPreferencesKey("auto_sync_interval_days")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        val encryptedKey = prefs[Keys.ENCRYPTED_API_KEY].orEmpty()
        val decryptedKey = if (encryptedKey.isNotBlank()) ApiKeyCrypto.decrypt(encryptedKey) else ""

        val theme = prefs[Keys.THEME_MODE]
            ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.SYSTEM

        val syncMode = prefs[Keys.SYNC_MODE]
            ?.let { runCatching { SyncMode.valueOf(it) }.getOrNull() }
            ?: SyncMode.AUTO

        val cachedModels = prefs[Keys.CACHED_MODELS_JSON]
            ?.takeIf { it.isNotBlank() }
            ?.let { raw -> runCatching { json.decodeFromString<List<GeminiModelInfo>>(raw) }.getOrNull() }
            ?.takeIf { it.isNotEmpty() }
            ?: AppSettings.defaultFallbackModels

        val searchHistory = prefs[Keys.SEARCH_HISTORY_JSON]
            ?.takeIf { it.isNotBlank() }
            ?.let { raw -> runCatching { json.decodeFromString<List<String>>(raw) }.getOrNull() }
            ?: emptyList()

        AppSettings(
            apiKey = decryptedKey,
            selectedModelId = prefs[Keys.SELECTED_MODEL_ID]?.takeIf { it.isNotBlank() }
                ?: AppSettings.DEFAULT_MODEL_ID,
            syncMode = syncMode,
            allowAiSubcategories = prefs[Keys.ALLOW_AI_SUBCATEGORIES] ?: true,
            themeMode = theme,
            cachedModels = cachedModels,
            searchHistory = searchHistory,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: false,
            notificationIntervalDays = (prefs[Keys.NOTIFICATION_INTERVAL_DAYS] ?: 1).coerceIn(1, 3),
            autoSyncWifiEnabled = prefs[Keys.AUTO_SYNC_WIFI_ENABLED] ?: false,
            autoSyncIntervalDays = (prefs[Keys.AUTO_SYNC_INTERVAL_DAYS] ?: 3).coerceIn(2, 5)
        )
    }

    suspend fun saveApiKey(rawApiKey: String) {
        val trimmed = rawApiKey.trim()
        val encrypted = if (trimmed.isEmpty()) "" else ApiKeyCrypto.encrypt(trimmed)
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.ENCRYPTED_API_KEY] = encrypted
        }
    }

    suspend fun setSelectedModelId(modelId: String) {
        val cleanId = modelId.trim().removePrefix("models/")
        if (cleanId.isEmpty()) return
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.SELECTED_MODEL_ID] = cleanId
        }
    }

    suspend fun setSyncMode(mode: SyncMode) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.SYNC_MODE] = mode.name
        }
    }

    suspend fun setAllowAiSubcategories(allowed: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.ALLOW_AI_SUBCATEGORIES] = allowed
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    suspend fun saveCachedModels(models: List<GeminiModelInfo>) {
        if (models.isEmpty()) return
        val encoded = json.encodeToString(models)
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.CACHED_MODELS_JSON] = encoded
        }
    }

    suspend fun addSearchHistoryQuery(rawQuery: String) {
        val clean = rawQuery.trim()
        if (clean.length < 2) return
        context.settingsDataStore.edit { prefs ->
            val current = prefs[Keys.SEARCH_HISTORY_JSON]
                ?.takeIf { it.isNotBlank() }
                ?.let { raw -> runCatching { json.decodeFromString<List<String>>(raw) }.getOrNull() }
                ?: emptyList()
            val updated = buildList {
                add(clean)
                current.filterNot { it.equals(clean, ignoreCase = true) }
                    .take(7)
                    .forEach { add(it) }
            }
            prefs[Keys.SEARCH_HISTORY_JSON] = json.encodeToString(updated)
        }
    }

    suspend fun removeSearchHistoryQuery(query: String) {
        context.settingsDataStore.edit { prefs ->
            val current = prefs[Keys.SEARCH_HISTORY_JSON]
                ?.takeIf { it.isNotBlank() }
                ?.let { raw -> runCatching { json.decodeFromString<List<String>>(raw) }.getOrNull() }
                ?: emptyList()
            val updated = current.filterNot { it.equals(query, ignoreCase = true) }
            prefs[Keys.SEARCH_HISTORY_JSON] = json.encodeToString(updated)
        }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.NOTIFICATIONS_ENABLED] = enabled
        }
    }

    suspend fun setNotificationIntervalDays(days: Int) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.NOTIFICATION_INTERVAL_DAYS] = days.coerceIn(1, 3)
        }
    }

    suspend fun setAutoSyncWifiEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.AUTO_SYNC_WIFI_ENABLED] = enabled
        }
    }

    suspend fun setAutoSyncIntervalDays(days: Int) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.AUTO_SYNC_INTERVAL_DAYS] = days.coerceIn(2, 5)
        }
    }
}
