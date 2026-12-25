package com.usman.atmwatcher.notification

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * Plays the user's selected custom alarm tone directly on Android's USAGE_ALARM audio stream.
 *
 * Playing directly via MediaPlayer (with Ringtone fallback) avoids Xiaomi/MIUI silently
 * overriding NotificationChannel custom sounds with the default notification beep.
 */
object AlarmSoundPlayer {

    private const val TAG = "AlarmSoundPlayer"
    private const val MAX_ALARM_DURATION_MS = 120_000L // 2-minute safety auto-stop

    private val lock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var mediaPlayer: MediaPlayer? = null
    private var fallbackRingtone: Ringtone? = null
    private val autoStopRunnable = Runnable { stop() }

    fun playLooping(context: Context, customAlarmUri: String) {
        val appContext = context.applicationContext
        val uri: Uri = customAlarmUri.takeIf { it.isNotBlank() }?.let {
            runCatching { Uri.parse(it) }.getOrNull()
        } ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: return

        synchronized(lock) {
            stopLocked()

            val alarmAttrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val startedWithMediaPlayer = runCatching {
                val mp = MediaPlayer().apply {
                    setAudioAttributes(alarmAttrs)
                    setDataSource(appContext, uri)
                    isLooping = true
                    prepare()
                    start()
                }
                mediaPlayer = mp
                true
            }.getOrElse { e ->
                Log.w(TAG, "MediaPlayer failed for $uri (${e.message}), trying Ringtone fallback")
                false
            }

            if (!startedWithMediaPlayer) {
                runCatching {
                    val rt = RingtoneManager.getRingtone(appContext, uri)
                    if (rt != null) {
                        rt.audioAttributes = alarmAttrs
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            rt.isLooping = true
                        }
                        rt.play()
                        fallbackRingtone = rt
                    }
                }.onFailure { e ->
                    Log.e(TAG, "Fallback Ringtone also failed: ${e.message}")
                }
            }

            mainHandler.removeCallbacks(autoStopRunnable)
            mainHandler.postDelayed(autoStopRunnable, MAX_ALARM_DURATION_MS)
        }
    }

    fun stop() {
        synchronized(lock) {
            stopLocked()
        }
    }

    private fun stopLocked() {
        mainHandler.removeCallbacks(autoStopRunnable)
        mediaPlayer?.let { mp ->
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
        mediaPlayer = null

        fallbackRingtone?.let { rt ->
            runCatching { if (rt.isPlaying) rt.stop() }
        }
        fallbackRingtone = null
    }
}
