package com.usman.atmwatcher.notification

import android.util.Log
import com.usman.atmwatcher.data.settings.WatcherSettings
import com.usman.atmwatcher.model.AlertEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Optional, opt-in (off by default) Telegram alert forwarder.
 *
 * Strictly communicates ONLY with https://api.telegram.org when explicitly enabled
 * by the user in Settings with their own Bot Token and Chat ID.
 */
object TelegramNotifier {

    private const val TAG = "TelegramNotifier"

    suspend fun sendIfEnabled(settings: WatcherSettings, event: AlertEvent): Boolean {
        if (!settings.telegramEnabled) return false
        val token = settings.telegramBotToken.trim()
        val chatId = settings.telegramChatId.trim()
        if (token.isEmpty() || chatId.isEmpty()) return false

        return withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                val url = URL("https://api.telegram.org/bot$token/sendMessage")
                connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 8_000
                    readTimeout = 8_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                }

                val body = JSONObject().apply {
                    put("chat_id", chatId)
                    put("text", "[${event.severity}] ${event.title}\n${event.message}")
                }.toString()

                OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(body)
                    writer.flush()
                }

                val code = connection.responseCode
                if (code !in 200..299) {
                    Log.w(TAG, "Telegram API returned HTTP $code")
                    false
                } else {
                    true
                }
            } catch (e: Exception) {
                Log.w(TAG, "Telegram send failed: ${e.message}")
                false
            } finally {
                connection?.disconnect()
            }
        }
    }
}
