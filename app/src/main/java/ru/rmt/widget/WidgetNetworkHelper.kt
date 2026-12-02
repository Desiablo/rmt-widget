package ru.rmt.widget

import android.content.Context
import android.content.res.Configuration
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object WidgetNetworkHelper {
    const val BASE_URL = "https://rmt-schedule-bot.onrender.com"
    const val PREFS_NAME = "rmt_widget_prefs"

    fun fetchWidgetJsonWithRetry(group: String): String? {
        val endpoint = "$BASE_URL/api/widget?group=${URLEncoder.encode(group, "UTF-8")}"
        for (attempt in 1..2) {
            try {
                val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 30000
                    readTimeout = 30000
                    requestMethod = "GET"
                    setRequestProperty("Cache-Control", "no-cache")
                }
                if (conn.responseCode == 200) {
                    return conn.inputStream.bufferedReader().use { it.readText() }
                }
            } catch (_: Exception) {
                if (attempt == 1) {
                    try {
                        Thread.sleep(3500)
                    } catch (_: InterruptedException) {
                    }
                }
            }
        }
        return null
    }

    fun fetchAppDataJsonWithRetry(group: String): String? {
        val endpoint = "$BASE_URL/api/app-data?group=${URLEncoder.encode(group, "UTF-8")}"
        for (attempt in 1..2) {
            try {
                val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 30000
                    readTimeout = 30000
                    requestMethod = "GET"
                    setRequestProperty("Cache-Control", "no-cache")
                }
                if (conn.responseCode == 200) {
                    return conn.inputStream.bufferedReader().use { it.readText() }
                }
            } catch (_: Exception) {
                if (attempt == 1) {
                    try {
                        Thread.sleep(3500)
                    } catch (_: InterruptedException) {
                    }
                }
            }
        }
        return null
    }

    enum class WidgetThemeMode {
        RMT_DARK, SYSTEM, GLASS
    }

    fun resolveThemeMode(context: Context): WidgetThemeMode {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return when (prefs.getString("widget_theme", "rmt_dark")) {
            "system" -> WidgetThemeMode.SYSTEM
            "glass" -> WidgetThemeMode.GLASS
            else -> WidgetThemeMode.RMT_DARK
        }
    }

    fun isSystemLight(context: Context): Boolean {
        val nightModeFlags = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return nightModeFlags == Configuration.UI_MODE_NIGHT_NO
    }
}
