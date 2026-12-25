package com.usman.atmwatcher.notification

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Dismisses an ongoing critical alarm notification when the user taps "Dismiss Alarm".
 */
class AlertDismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AlarmSoundPlayer.stop()
        val id = intent.getIntExtra(AlertNotifier.EXTRA_NOTIFICATION_ID, -1)
        if (id != -1 && id != AlertNotifier.FOREGROUND_NOTIFICATION_ID) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.cancel(id)
        }
    }
}
