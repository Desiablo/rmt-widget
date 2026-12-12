package ru.rmt.widget

import android.content.Context
import android.content.res.Configuration
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object WidgetNetworkHelper {
    const val BASE_URL = "https://rmt-schedule-bot.onrender.com"
    const val PREFS_NAME = "rmt_widget_prefs"

    private fun fetchUrlWithRetry(endpoint: String): String? {
        for (attempt in 1..2) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 25000
                    readTimeout = 25000
                    requestMethod = "GET"
                    setRequestProperty("Cache-Control", "no-cache")
                    setRequestProperty("User-Agent", "RMT-Widget-Android/${BuildConfig.VERSION_NAME}")
                }
                if (conn.responseCode == 200) {
                    return conn.inputStream.bufferedReader().use { it.readText() }
                }
            } catch (_: Exception) {
                if (attempt == 1) {
                    try {
                        Thread.sleep(2500)
                    } catch (_: InterruptedException) {
                        return null
                    }
                }
            } finally {
                conn?.disconnect()
            }
        }
        return null
    }

    fun fetchWidgetJsonWithRetry(group: String): String? {
        val encoded = URLEncoder.encode(group, "UTF-8")
        return fetchUrlWithRetry("$BASE_URL/api/widget?group=$encoded")
    }

    fun fetchAppDataJsonWithRetry(group: String): String? {
        val encoded = URLEncoder.encode(group, "UTF-8")
        return fetchUrlWithRetry("$BASE_URL/api/app-data?group=$encoded")
    }

    enum class WidgetThemeMode {
        RMT_DARK, SYSTEM, GLASS, LIQUID_GLASS, AMOLED, CLEAR, MATERIAL_YOU
    }

    fun resolveThemeMode(context: Context): WidgetThemeMode {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return when (prefs.getString("widget_theme", "rmt_dark")) {
            "system" -> WidgetThemeMode.SYSTEM
            "glass" -> WidgetThemeMode.GLASS
            "liquid_glass" -> WidgetThemeMode.LIQUID_GLASS
            "amoled" -> WidgetThemeMode.AMOLED
            "clear" -> WidgetThemeMode.CLEAR
            "material_you" -> WidgetThemeMode.MATERIAL_YOU
            else -> WidgetThemeMode.RMT_DARK
        }
    }

    fun isSystemLight(context: Context): Boolean {
        val nightModeFlags = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return nightModeFlags == Configuration.UI_MODE_NIGHT_NO
    }
}
