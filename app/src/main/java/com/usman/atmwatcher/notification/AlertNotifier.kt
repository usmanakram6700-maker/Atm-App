package com.usman.atmwatcher.notification

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.usman.atmwatcher.MainActivity
import com.usman.atmwatcher.R
import com.usman.atmwatcher.model.AlertEvent
import com.usman.atmwatcher.model.AlertSeverity

class AlertNotifier(private val context: Context) {

    companion object {
        const val CHANNEL_CRITICAL_PREFIX = "atm_critical_alerts_"
        const val CHANNEL_WARNING = "atm_warning_alerts"
        const val CHANNEL_RECOVERED = "atm_recovered_alerts"
        const val CHANNEL_FOREGROUND_SERVICE = "atm_watcher_service"

        const val FOREGROUND_NOTIFICATION_ID = 1001
        const val EXTRA_OPEN_ALERTS_TAB = "extra_open_alerts_tab"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"

        private val CRITICAL_VIBRATION = longArrayOf(0, 600, 250, 600, 250, 800)
        private val WARNING_VIBRATION = longArrayOf(0, 350, 200, 350)
    }

    fun ensureChannels(customAlarmUri: String = ""): String {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val resolvedSoundUri: Uri? = customAlarmUri.takeIf { it.isNotBlank() }?.let {
            runCatching { Uri.parse(it) }.getOrNull()
        } ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        val suffix = (customAlarmUri.hashCode() and 0x7FFFFFFF).toString(16)
        val criticalChannelId = "${CHANNEL_CRITICAL_PREFIX}alarm_$suffix"

        // Clean up any outdated critical channels so Android uses the newly chosen alarm tone
        manager.notificationChannels
            .filter { it.id.startsWith(CHANNEL_CRITICAL_PREFIX) && it.id != criticalChannelId }
            .forEach { manager.deleteNotificationChannel(it.id) }
        // Also remove legacy unversioned channel from v1.0 if present
        manager.deleteNotificationChannel("atm_critical_alerts")

        val alarmAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val criticalChannel = NotificationChannel(
            criticalChannelId,
            "ATM Critical Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Critical ATM outages, hardware faults, and Dashboard alarms."
            enableVibration(true)
            vibrationPattern = CRITICAL_VIBRATION
            // Sound is played directly by AlarmSoundPlayer on USAGE_ALARM so MIUI never overrides it
            setSound(null, null)
            setBypassDnd(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val warningChannel = NotificationChannel(
            CHANNEL_WARNING,
            "ATM Low Cash Warnings",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Low cash and total cash threshold warnings."
            enableVibration(true)
            vibrationPattern = WARNING_VIBRATION
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val recoveredChannel = NotificationChannel(
            CHANNEL_RECOVERED,
            "ATM Recovery Info",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Informational alerts when a previously reported ATM issue recovers."
        }

        val serviceChannel = NotificationChannel(
            CHANNEL_FOREGROUND_SERVICE,
            "ATM Watcher Background Service",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Persistent low-priority indicator that ATM Watcher is running."
            setShowBadge(false)
        }

        manager.createNotificationChannels(
            listOf(criticalChannel, warningChannel, recoveredChannel, serviceChannel)
        )

        return criticalChannelId
    }

    fun buildForegroundNotification(
        isWatching: Boolean = true,
        statusText: String = if (isWatching) "Watching configured ATM monitoring app" else "Monitoring paused by user"
    ): Notification {
        ensureChannels()
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleIntent = Intent(context, WatcherToggleReceiver::class.java).apply {
            putExtra(WatcherToggleReceiver.EXTRA_SET_WATCHING, !isWatching)
        }
        val togglePending = PendingIntent.getBroadcast(
            context,
            if (isWatching) 101 else 102,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val actionLabel = if (isWatching) "Stop Watching" else "Start Watching"

        return NotificationCompat.Builder(context, CHANNEL_FOREGROUND_SERVICE)
            .setSmallIcon(R.drawable.ic_notification_atm)
            .setContentTitle(if (isWatching) "ATM Watcher running" else "Watcher is stopped")
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .addAction(0, actionLabel, togglePending)
            .build()
    }

    fun updateForegroundNotification(isWatching: Boolean) {
        if (!hasNotificationPermission()) return
        val notification = buildForegroundNotification(isWatching = isWatching)
        try {
            NotificationManagerCompat.from(context).notify(FOREGROUND_NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        }
    }

    fun postAlert(
        event: AlertEvent,
        customAlarmUri: String = "",
        notificationId: Int = generateId(event)
    ) {
        // Neutral INFO audit entries are stored in Room Alert History only — never buzz/notify
        if (event.severity == AlertSeverity.INFO) return
        val criticalChannelId = ensureChannels(customAlarmUri)
        if (!hasNotificationPermission()) return

        val channelId = when (event.severity) {
            AlertSeverity.CRITICAL -> criticalChannelId
            AlertSeverity.WARNING -> CHANNEL_WARNING
            AlertSeverity.RECOVERED, AlertSeverity.INFO -> CHANNEL_RECOVERED
        }

        val openLogIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_ALERTS_TAB, true)
        }
        val contentPending = PendingIntent.getActivity(
            context,
            notificationId,
            openLogIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification_atm)
            .setContentTitle(event.title)
            .setContentText(event.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(event.message))
            .setContentIntent(contentPending)
            .setAutoCancel(event.severity != AlertSeverity.CRITICAL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setWhen(event.timestamp)

        when (event.severity) {
            AlertSeverity.CRITICAL -> {
                val dismissIntent = Intent(context, AlertDismissReceiver::class.java).apply {
                    putExtra(EXTRA_NOTIFICATION_ID, notificationId)
                }
                val dismissPending = PendingIntent.getBroadcast(
                    context,
                    notificationId,
                    dismissIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder
                    .setPriority(NotificationCompat.PRIORITY_MAX)
                    .setCategory(NotificationCompat.CATEGORY_ALARM)
                    .setVibrate(CRITICAL_VIBRATION)
                    .setOngoing(true)
                    .addAction(0, "Dismiss Alarm", dismissPending)
            }

            AlertSeverity.WARNING -> {
                builder
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
                    .setVibrate(WARNING_VIBRATION)
            }

            AlertSeverity.RECOVERED, AlertSeverity.INFO -> {
                builder
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
            }
        }

        val notification = builder.build()
        if (event.severity == AlertSeverity.CRITICAL) {
            // Play user's exact custom alarm tone directly on USAGE_ALARM stream (reliable on MIUI)
            AlarmSoundPlayer.playLooping(context, customAlarmUri)
        }

        try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (_: SecurityException) {
            // Permission revoked between check and notify
        }
    }

    fun cancelAllAlertNotifications() {
        AlarmSoundPlayer.stop()
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.activeNotifications
            .filter { it.id != FOREGROUND_NOTIFICATION_ID }
            .forEach { manager.cancel(it.id) }
    }

    private fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun generateId(event: AlertEvent): Int {
        val raw = ("${event.atmId}:${event.conditionKey}:${event.severity}".hashCode() and 0x7FFFFFFF)
        return if (raw == FOREGROUND_NOTIFICATION_ID) raw + 1 else (raw % 900_000) + 2000
    }
}
