package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import com.example.data.remote.GeminiConnectionConfig
import com.example.data.remote.GeminiModelInfo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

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

enum class ConnectionMode(val label: String, val subtitle: String) {
    GAS_PROXY(
        label = "GAS-шлюз",
        subtitle = "Работает в РФ без VPN через ваш Google Apps Script Web App"
    ),
    DIRECT_GEMINI(
        label = "Прямой API",
        subtitle = "Прямое подключение к generativelanguage.googleapis.com"
    )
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
    val autoSyncIntervalDays: Int = 3,
    val connectionMode: ConnectionMode = ConnectionMode.GAS_PROXY,
    val gasWebAppUrl: String = DEFAULT_GAS_WEB_APP_URL,
    val gasAppSecret: String = "",
    val deviceId: String = "",
    val sharedFeedsBaseUrl: String = DEFAULT_SHARED_FEEDS_BASE_URL,
    val useSharedServerFeed: Boolean = true,
    val hasCompletedOnboarding: Boolean = false
) {
    val isAiReady: Boolean
        get() = apiKey.isNotBlank() ||
            (connectionMode == ConnectionMode.GAS_PROXY &&
                (gasWebAppUrl.trim().startsWith("https://") || gasWebAppUrl.trim().startsWith("http://")))

    val isSharedServerFeedReady: Boolean
        get() = useSharedServerFeed &&
            (sharedFeedsBaseUrl.trim().startsWith("https://") || sharedFeedsBaseUrl.trim().startsWith("http://"))

    val isSyncReady: Boolean
        get() = isSharedServerFeedReady || isAiReady

    val isGasGatewayActive: Boolean
        get() = connectionMode == ConnectionMode.GAS_PROXY &&
            (gasWebAppUrl.trim().startsWith("https://") || gasWebAppUrl.trim().startsWith("http://"))

    fun toConnectionConfig(
        overrideApiKey: String? = null,
        overrideGasUrl: String? = null,
        overrideGasSecret: String? = null,
        overrideConnectionMode: ConnectionMode? = null
    ): GeminiConnectionConfig = GeminiConnectionConfig(
        connectionMode = overrideConnectionMode ?: connectionMode,
        gasWebAppUrl = (overrideGasUrl ?: gasWebAppUrl).trim(),
        gasAppSecret = (overrideGasSecret ?: gasAppSecret).trim(),
        deviceId = deviceId.trim(),
        apiKey = (overrideApiKey ?: apiKey).trim()
    )

    companion object {
        const val DEFAULT_MODEL_ID = "gemini-3.1-flash-lite"
        const val DEFAULT_GAS_WEB_APP_URL =
            "https://script.google.com/macros/s/AKfycbyP3w8bGJMFRCsimiK4NALJOJFGgVIg6JWMCZn7ZWIVaiWi9_Pna-ZYPfQQ3W9nNlk9Qw/exec"
        const val DEFAULT_SHARED_FEEDS_BASE_URL =
            "https://jade-beijinho-b7e2cc.netlify.app/feeds/"
        private const val GAS_SECRET_PLACEHOLDER = "GAS_APP_SECRET_PLACEHOLDER"

        internal fun defaultBuildConfigGasSecret(): String {
            val raw = runCatching { BuildConfig.GAS_APP_SECRET }.getOrDefault("").trim()
            return if (raw.isBlank() || raw == GAS_SECRET_PLACEHOLDER) "" else raw
        }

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
        val CONNECTION_MODE = stringPreferencesKey("connection_mode")
        val GAS_WEB_APP_URL = stringPreferencesKey("gas_web_app_url")
        val ENCRYPTED_GAS_APP_SECRET = stringPreferencesKey("encrypted_gas_app_secret")
        val GAS_SECRET_EXPLICITLY_SET = booleanPreferencesKey("gas_secret_explicitly_set")
        val DEVICE_ID = stringPreferencesKey("device_uuid")
        val SHARED_FEEDS_BASE_URL = stringPreferencesKey("shared_feeds_base_url")
        val USE_SHARED_SERVER_FEED = booleanPreferencesKey("use_shared_server_feed")
        val HAS_COMPLETED_ONBOARDING = booleanPreferencesKey("has_completed_onboarding")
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

        val connectionMode = prefs[Keys.CONNECTION_MODE]
            ?.let { runCatching { ConnectionMode.valueOf(it) }.getOrNull() }
            ?: ConnectionMode.GAS_PROXY

        val gasWebAppUrl = prefs[Keys.GAS_WEB_APP_URL]
            ?: AppSettings.DEFAULT_GAS_WEB_APP_URL

        val sharedFeedsBaseUrl = prefs[Keys.SHARED_FEEDS_BASE_URL]
            ?.takeIf { it.isNotBlank() }
            ?: AppSettings.DEFAULT_SHARED_FEEDS_BASE_URL

        val gasSecretExplicitlySet = prefs[Keys.GAS_SECRET_EXPLICITLY_SET] ?: false
        val encryptedGasSecret = prefs[Keys.ENCRYPTED_GAS_APP_SECRET].orEmpty()
        val decryptedGasSecret = when {
            encryptedGasSecret.isNotBlank() -> ApiKeyCrypto.decrypt(encryptedGasSecret)
            gasSecretExplicitlySet -> ""
            else -> AppSettings.defaultBuildConfigGasSecret()
        }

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
            autoSyncIntervalDays = (prefs[Keys.AUTO_SYNC_INTERVAL_DAYS] ?: 3).coerceIn(2, 5),
            connectionMode = connectionMode,
            gasWebAppUrl = gasWebAppUrl,
            gasAppSecret = decryptedGasSecret,
            deviceId = prefs[Keys.DEVICE_ID].orEmpty(),
            sharedFeedsBaseUrl = sharedFeedsBaseUrl,
            useSharedServerFeed = prefs[Keys.USE_SHARED_SERVER_FEED] ?: true,
            hasCompletedOnboarding = prefs[Keys.HAS_COMPLETED_ONBOARDING] ?: false
        )
    }

    /**
     * Generates and persists a stable device UUID once for GAS proxy rate limiting.
     */
    suspend fun ensureDeviceId(): String {
        val current = context.settingsDataStore.data.first()[Keys.DEVICE_ID].orEmpty()
        if (current.isNotBlank()) return current

        val generated = UUID.randomUUID().toString()
        var resolved = generated
        context.settingsDataStore.edit { prefs ->
            val existing = prefs[Keys.DEVICE_ID].orEmpty()
            if (existing.isNotBlank()) {
                resolved = existing
            } else {
                prefs[Keys.DEVICE_ID] = generated
            }
        }
        return resolved
    }

    suspend fun getSettingsWithDeviceId(): AppSettings {
        val deviceId = ensureDeviceId()
        val current = settingsFlow.first()
        return if (current.deviceId.isBlank()) current.copy(deviceId = deviceId) else current
    }

    suspend fun setConnectionMode(mode: ConnectionMode) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.CONNECTION_MODE] = mode.name
        }
    }

    suspend fun saveGasWebAppUrl(rawUrl: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.GAS_WEB_APP_URL] = rawUrl.trim()
        }
    }

    suspend fun saveGasAppSecret(rawSecret: String) {
        val trimmed = rawSecret.trim()
        val encrypted = if (trimmed.isEmpty()) "" else ApiKeyCrypto.encrypt(trimmed)
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.ENCRYPTED_GAS_APP_SECRET] = encrypted
            prefs[Keys.GAS_SECRET_EXPLICITLY_SET] = true
        }
    }

    suspend fun saveGasConfig(webAppUrl: String, appSecret: String) {
        val cleanUrl = webAppUrl.trim()
        val cleanSecret = appSecret.trim()
        val encryptedSecret = if (cleanSecret.isEmpty()) "" else ApiKeyCrypto.encrypt(cleanSecret)
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.GAS_WEB_APP_URL] = cleanUrl
            prefs[Keys.ENCRYPTED_GAS_APP_SECRET] = encryptedSecret
            prefs[Keys.GAS_SECRET_EXPLICITLY_SET] = true
        }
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

    suspend fun setUseSharedServerFeed(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.USE_SHARED_SERVER_FEED] = enabled
        }
    }

    suspend fun saveSharedFeedsBaseUrl(rawUrl: String) {
        val trimmed = rawUrl.trim()
        val normalized = if (trimmed.isBlank()) {
            AppSettings.DEFAULT_SHARED_FEEDS_BASE_URL
        } else {
            trimmed.trimEnd('/') + "/"
        }
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.SHARED_FEEDS_BASE_URL] = normalized
        }
    }

    suspend fun setHasCompletedOnboarding(completed: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.HAS_COMPLETED_ONBOARDING] = completed
        }
    }
}
