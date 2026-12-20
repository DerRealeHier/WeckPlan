package at.nichtzuspaet.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import at.nichtzuspaet.app.model.ActiveCountdown
import at.nichtzuspaet.app.model.AppSettings
import at.nichtzuspaet.app.model.BackgroundStyle
import at.nichtzuspaet.app.model.DesignTheme
import at.nichtzuspaet.app.model.UntisConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore(name = "nicht_zu_spaet_settings")

class SettingsStore(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    private object Keys {
        val THEME = stringPreferencesKey("design_theme")
        val BACKGROUND_STYLE = stringPreferencesKey("background_style")
        val DEBUG_LOGGING = booleanPreferencesKey("debug_logging_enabled")
        val DEFAULT_PREP = intPreferencesKey("default_prep_lead_min")
        val DEFAULT_BUFFER = intPreferencesKey("default_arrival_buffer_min")
        val DEFAULT_MAX_PULL = intPreferencesKey("default_max_pull_forward_min")
        val DEFAULT_DEP_REMINDER_ENABLED = booleanPreferencesKey("default_dep_reminder_enabled")
        val DEFAULT_DEP_REMINDER_MIN = intPreferencesKey("default_dep_reminder_min")
        val LIVE_COMPANION_ENABLED = booleanPreferencesKey("live_companion_feature_enabled")
        val ACTIVE_COUNTDOWN = stringPreferencesKey("active_countdown_json")
        val UNTIS_CONFIG = stringPreferencesKey("untis_config_json")
        val CITY_PRESET_ID = stringPreferencesKey("city_preset_id")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val theme = prefs[Keys.THEME]?.let { runCatching { DesignTheme.valueOf(it) }.getOrNull() }
            ?: DesignTheme.DAY
        val bgStyle = prefs[Keys.BACKGROUND_STYLE]?.let { runCatching { BackgroundStyle.valueOf(it) }.getOrNull() }
            ?: BackgroundStyle.ANIMATED_SKYLINE
        val debugLogging = prefs[Keys.DEBUG_LOGGING] ?: false
        AppLogger.enabled = debugLogging
        val countdown = prefs[Keys.ACTIVE_COUNTDOWN]?.let {
            runCatching { json.decodeFromString<ActiveCountdown>(it) }.getOrNull()
        }?.takeIf { it.arrivalEpochMillis > System.currentTimeMillis() - 10 * 60_000L }
        val untis = prefs[Keys.UNTIS_CONFIG]?.let {
            runCatching { json.decodeFromString<UntisConfig>(it) }.getOrNull()
        }?.let { cfg ->
            cfg.copy(password = CryptoHelper.decrypt(cfg.password))
        } ?: UntisConfig()

        AppSettings(
            designTheme = theme,
            backgroundStyle = bgStyle,
            debugLoggingEnabled = debugLogging,
            defaultPrepLeadMinutes = prefs[Keys.DEFAULT_PREP] ?: 90,
            defaultArrivalBufferMinutes = prefs[Keys.DEFAULT_BUFFER] ?: 8,
            defaultMaxPullForwardMinutes = prefs[Keys.DEFAULT_MAX_PULL] ?: 30,
            defaultDepartureReminderEnabled = prefs[Keys.DEFAULT_DEP_REMINDER_ENABLED] ?: true,
            defaultDepartureReminderMinutes = prefs[Keys.DEFAULT_DEP_REMINDER_MIN] ?: 10,
            liveCompanionFeatureEnabled = prefs[Keys.LIVE_COMPANION_ENABLED] ?: true,
            activeCountdown = countdown,
            untisConfig = untis,
            cityPresetId = prefs[Keys.CITY_PRESET_ID] ?: "auto",
        )
    }

    suspend fun setDesignTheme(theme: DesignTheme) {
        context.dataStore.edit { it[Keys.THEME] = theme.name }
    }

    suspend fun toggleDesignTheme(current: DesignTheme) {
        setDesignTheme(if (current == DesignTheme.DAY) DesignTheme.NIGHT else DesignTheme.DAY)
    }

    suspend fun updateDefaults(prepLead: Int, buffer: Int, maxPull: Int) {
        context.dataStore.edit {
            it[Keys.DEFAULT_PREP] = prepLead.coerceIn(10, 240)
            it[Keys.DEFAULT_BUFFER] = buffer.coerceIn(0, 60)
            it[Keys.DEFAULT_MAX_PULL] = maxPull.coerceIn(0, 90)
        }
    }

    suspend fun updateCompanionDefaults(
        depReminderEnabled: Boolean,
        depReminderMinutes: Int,
        liveCompanionEnabled: Boolean,
    ) {
        context.dataStore.edit {
            it[Keys.DEFAULT_DEP_REMINDER_ENABLED] = depReminderEnabled
            it[Keys.DEFAULT_DEP_REMINDER_MIN] = depReminderMinutes.coerceIn(2, 45)
            it[Keys.LIVE_COMPANION_ENABLED] = liveCompanionEnabled
        }
    }

    suspend fun setActiveCountdown(countdown: ActiveCountdown?) {
        context.dataStore.edit {
            if (countdown == null) {
                it.remove(Keys.ACTIVE_COUNTDOWN)
            } else {
                it[Keys.ACTIVE_COUNTDOWN] = json.encodeToString(countdown)
            }
        }
    }

    suspend fun setUntisConfig(config: UntisConfig) {
        val secured = config.copy(password = CryptoHelper.encrypt(config.password))
        context.dataStore.edit {
            it[Keys.UNTIS_CONFIG] = json.encodeToString(secured)
        }
    }

    suspend fun setCityPreset(presetId: String) {
        context.dataStore.edit {
            it[Keys.CITY_PRESET_ID] = presetId
        }
    }

    suspend fun setBackgroundStyle(style: BackgroundStyle) {
        context.dataStore.edit {
            it[Keys.BACKGROUND_STYLE] = style.name
        }
    }

    suspend fun setDebugLoggingEnabled(enabled: Boolean) {
        AppLogger.enabled = enabled
        context.dataStore.edit {
            it[Keys.DEBUG_LOGGING] = enabled
        }
        if (enabled) {
            AppLogger.log("System", "Diagnose-Log aktiviert")
        }
    }
}
