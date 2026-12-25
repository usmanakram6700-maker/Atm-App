package com.usman.atmwatcher.data.settings

data class WatcherSettings(
    val targetPackageName: String = DEFAULT_TARGET_PACKAGE,
    val pollingIntervalSeconds: Int = 60,
    val autoRefreshAndCollect: Boolean = true,
    val autoLaunchTargetApp: Boolean = true,
    val returnToWatcherAfterSync: Boolean = true,
    val wakeScreenOnCheck: Boolean = false,
    val ocrFallbackEnabled: Boolean = true,
    val alarmSoundUri: String = "",
    val alarmSoundTitle: String = "Default Alarm",
    val telegramEnabled: Boolean = false,
    val telegramBotToken: String = "",
    val telegramChatId: String = "",
    val onboardingCompleted: Boolean = false,
    // Feature 1: SESSION_NEEDS_ATTENTION detection
    val sessionAttentionKeywords: List<String> = DEFAULT_SESSION_KEYWORDS,
    val unreadableGraceCount: Int = DEFAULT_UNREADABLE_GRACE_COUNT,
    // Feature 2: Persistent status overlay
    val showStatusOverlay: Boolean = false,
    val overlayStyle: String = OVERLAY_STYLE_BORDER,
    val overlayCorner: String = OVERLAY_CORNER_TOP_RIGHT,
    val overlayOpacity: Float = 0.85f,
    val overlayDotSizeDp: Int = 18,
    // Feature 3: Manual start/stop control
    val isWatchingEnabled: Boolean = true,
    val keepForegroundWhenStopped: Boolean = false
) {
    companion object {
        const val DEFAULT_TARGET_PACKAGE = "com.qubits.ubl.atm.prod"
        val POLLING_PRESETS_SECONDS = listOf(30, 60, 120, 300)

        val DEFAULT_SESSION_KEYWORDS = listOf(
            "session",
            "expired",
            "timeout",
            "please login again",
            "try again"
        )
        const val DEFAULT_UNREADABLE_GRACE_COUNT = 3

        const val OVERLAY_STYLE_BORDER = "BORDER"
        const val OVERLAY_STYLE_DOT = "DOT"

        const val OVERLAY_CORNER_TOP_LEFT = "TOP_LEFT"
        const val OVERLAY_CORNER_TOP_RIGHT = "TOP_RIGHT"
        const val OVERLAY_CORNER_BOTTOM_LEFT = "BOTTOM_LEFT"
        const val OVERLAY_CORNER_BOTTOM_RIGHT = "BOTTOM_RIGHT"
    }
}
