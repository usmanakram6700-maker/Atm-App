package com.usman.atmwatcher.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "atm_watcher_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val TARGET_PACKAGE = stringPreferencesKey("target_package_name")
        val POLLING_INTERVAL_SECONDS = intPreferencesKey("polling_interval_seconds")
        val AUTO_REFRESH_COLLECT = booleanPreferencesKey("auto_refresh_collect_v2")
        val AUTO_LAUNCH = booleanPreferencesKey("auto_launch_target_app_v2")
        val RETURN_TO_WATCHER = booleanPreferencesKey("return_to_watcher_after_sync")
        val WAKE_SCREEN_ON_CHECK = booleanPreferencesKey("wake_screen_on_check")
        val OCR_FALLBACK = booleanPreferencesKey("ocr_fallback_enabled")
        val ALARM_SOUND_URI = stringPreferencesKey("alarm_sound_uri")
        val ALARM_SOUND_TITLE = stringPreferencesKey("alarm_sound_title")
        val TELEGRAM_ENABLED = booleanPreferencesKey("telegram_enabled")
        val TELEGRAM_BOT_TOKEN = stringPreferencesKey("telegram_bot_token")
        val TELEGRAM_CHAT_ID = stringPreferencesKey("telegram_chat_id")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        // Feature 1
        val SESSION_KEYWORDS = stringPreferencesKey("session_attention_keywords")
        val UNREADABLE_GRACE_COUNT = intPreferencesKey("unreadable_grace_count")
        // Feature 2
        val SHOW_STATUS_OVERLAY = booleanPreferencesKey("show_status_overlay")
        val OVERLAY_STYLE = stringPreferencesKey("overlay_style")
        val OVERLAY_CORNER = stringPreferencesKey("overlay_corner")
        val OVERLAY_OPACITY = floatPreferencesKey("overlay_opacity")
        val OVERLAY_DOT_SIZE_DP = intPreferencesKey("overlay_dot_size_dp")
        // Feature 3
        val IS_WATCHING_ENABLED = booleanPreferencesKey("is_watching_enabled")
        val KEEP_FOREGROUND_WHEN_STOPPED = booleanPreferencesKey("keep_foreground_when_stopped")
    }

    val settingsFlow: Flow<WatcherSettings> = context.dataStore.data.map { prefs ->
        val rawKeywords = prefs[Keys.SESSION_KEYWORDS]
        val parsedKeywords = if (rawKeywords.isNullOrBlank()) {
            WatcherSettings.DEFAULT_SESSION_KEYWORDS
        } else {
            rawKeywords.split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .ifEmpty { WatcherSettings.DEFAULT_SESSION_KEYWORDS }
        }

        WatcherSettings(
            targetPackageName = prefs[Keys.TARGET_PACKAGE]?.trim()
                ?.ifEmpty { WatcherSettings.DEFAULT_TARGET_PACKAGE }
                ?: WatcherSettings.DEFAULT_TARGET_PACKAGE,
            pollingIntervalSeconds = (prefs[Keys.POLLING_INTERVAL_SECONDS] ?: 60).coerceIn(15, 3600),
            autoRefreshAndCollect = prefs[Keys.AUTO_REFRESH_COLLECT] ?: true,
            autoLaunchTargetApp = prefs[Keys.AUTO_LAUNCH] ?: true,
            returnToWatcherAfterSync = prefs[Keys.RETURN_TO_WATCHER] ?: true,
            wakeScreenOnCheck = prefs[Keys.WAKE_SCREEN_ON_CHECK] ?: false,
            ocrFallbackEnabled = prefs[Keys.OCR_FALLBACK] ?: true,
            alarmSoundUri = prefs[Keys.ALARM_SOUND_URI].orEmpty(),
            alarmSoundTitle = prefs[Keys.ALARM_SOUND_TITLE]?.ifBlank { "Default Alarm" } ?: "Default Alarm",
            telegramEnabled = prefs[Keys.TELEGRAM_ENABLED] ?: false,
            telegramBotToken = prefs[Keys.TELEGRAM_BOT_TOKEN].orEmpty(),
            telegramChatId = prefs[Keys.TELEGRAM_CHAT_ID].orEmpty(),
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            sessionAttentionKeywords = parsedKeywords,
            unreadableGraceCount = (prefs[Keys.UNREADABLE_GRACE_COUNT]
                ?: WatcherSettings.DEFAULT_UNREADABLE_GRACE_COUNT).coerceIn(1, 20),
            showStatusOverlay = prefs[Keys.SHOW_STATUS_OVERLAY] ?: false,
            overlayStyle = prefs[Keys.OVERLAY_STYLE] ?: WatcherSettings.OVERLAY_STYLE_BORDER,
            overlayCorner = prefs[Keys.OVERLAY_CORNER] ?: WatcherSettings.OVERLAY_CORNER_TOP_RIGHT,
            overlayOpacity = (prefs[Keys.OVERLAY_OPACITY] ?: 0.85f).coerceIn(0.2f, 1.0f),
            overlayDotSizeDp = (prefs[Keys.OVERLAY_DOT_SIZE_DP] ?: 18).coerceIn(12, 36),
            isWatchingEnabled = prefs[Keys.IS_WATCHING_ENABLED] ?: true,
            keepForegroundWhenStopped = prefs[Keys.KEEP_FOREGROUND_WHEN_STOPPED] ?: false
        )
    }

    suspend fun getSettings(): WatcherSettings = settingsFlow.first()

    suspend fun updateTargetPackageName(packageName: String) {
        context.dataStore.edit { it[Keys.TARGET_PACKAGE] = packageName.trim() }
    }

    suspend fun updatePollingIntervalSeconds(seconds: Int) {
        context.dataStore.edit { it[Keys.POLLING_INTERVAL_SECONDS] = seconds.coerceIn(15, 3600) }
    }

    suspend fun updateAutoRefreshAndCollect(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_REFRESH_COLLECT] = enabled }
    }

    suspend fun updateAutoLaunchTargetApp(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_LAUNCH] = enabled }
    }

    suspend fun updateReturnToWatcherAfterSync(enabled: Boolean) {
        context.dataStore.edit { it[Keys.RETURN_TO_WATCHER] = enabled }
    }

    suspend fun updateWakeScreenOnCheck(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WAKE_SCREEN_ON_CHECK] = enabled }
    }

    suspend fun updateOcrFallbackEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.OCR_FALLBACK] = enabled }
    }

    suspend fun updateAlarmSound(uri: String, title: String) {
        context.dataStore.edit {
            it[Keys.ALARM_SOUND_URI] = uri
            it[Keys.ALARM_SOUND_TITLE] = title.ifBlank { "Default Alarm" }
        }
    }

    suspend fun updateTelegramSettings(enabled: Boolean, botToken: String, chatId: String) {
        context.dataStore.edit {
            it[Keys.TELEGRAM_ENABLED] = enabled
            it[Keys.TELEGRAM_BOT_TOKEN] = botToken.trim()
            it[Keys.TELEGRAM_CHAT_ID] = chatId.trim()
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun updateSessionAttentionConfig(keywordsCsv: String, graceCount: Int) {
        context.dataStore.edit {
            it[Keys.SESSION_KEYWORDS] = keywordsCsv.trim()
            it[Keys.UNREADABLE_GRACE_COUNT] = graceCount.coerceIn(1, 20)
        }
    }

    suspend fun updateOverlaySettings(
        show: Boolean,
        style: String,
        corner: String,
        opacity: Float,
        dotSizeDp: Int
    ) {
        context.dataStore.edit {
            it[Keys.SHOW_STATUS_OVERLAY] = show
            it[Keys.OVERLAY_STYLE] = style
            it[Keys.OVERLAY_CORNER] = corner
            it[Keys.OVERLAY_OPACITY] = opacity.coerceIn(0.2f, 1.0f)
            it[Keys.OVERLAY_DOT_SIZE_DP] = dotSizeDp.coerceIn(12, 36)
        }
    }

    suspend fun updateIsWatchingEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.IS_WATCHING_ENABLED] = enabled }
    }

    suspend fun updateKeepForegroundWhenStopped(keep: Boolean) {
        context.dataStore.edit { it[Keys.KEEP_FOREGROUND_WHEN_STOPPED] = keep }
    }
}
