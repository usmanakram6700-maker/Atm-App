package com.usman.atmwatcher.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.usman.atmwatcher.AtmWatcherApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Handles the "Stop Watching" / "Start Watching" action button directly from
 * the persistent foreground service notification.
 */
class WatcherToggleReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val targetEnabled = intent.getBooleanExtra(EXTRA_SET_WATCHING, false)
        val app = context.applicationContext as? AtmWatcherApp ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                app.monitoringCoordinator.setWatchingEnabled(context.applicationContext, targetEnabled)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val EXTRA_SET_WATCHING = "extra_set_watching"
    }
}
