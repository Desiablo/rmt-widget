package ru.rmt.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class RmtWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateWidgetAsync(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, RmtWidgetProvider::class.java))
            onUpdate(context, manager, ids)
        }
    }

    companion object {
        const val ACTION_REFRESH = "ru.rmt.widget.ACTION_REFRESH"
        private val executor = Executors.newSingleThreadExecutor()

        fun refreshAll(context: Context) {
            val intent = Intent(context, RmtWidgetProvider::class.java).apply {
                action = ACTION_REFRESH
            }
            context.sendBroadcast(intent)
        }

        fun updateWidgetAsync(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val prefs = context.getSharedPreferences("rmt_widget_prefs", Context.MODE_PRIVATE)
            val group = prefs.getString("group", "АТ-26") ?: "АТ-26"
            val baseUrl = (prefs.getString("server_url", "https://rmt-schedule-bot.onrender.com") ?: "")
                .trimEnd('/')

            // Click on widget -> refresh immediately
            val refreshIntent = Intent(context, RmtWidgetProvider::class.java).apply {
                action = ACTION_REFRESH
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                appWidgetId,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            executor.execute {
                val views = RemoteViews(context.packageName, R.layout.widget_rmt)
                views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)
                views.setTextViewText(R.id.tv_group_badge, group)

                try {
                    val endpoint = "$baseUrl/api/widget?group=${java.net.URLEncoder.encode(group, "UTF-8")}"
                    val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 10000
                        readTimeout = 10000
                        requestMethod = "GET"
                    }
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(body)

                    views.setTextViewText(R.id.tv_status_label, json.optString("statusLabel", "СЛЕДУЮЩАЯ ПАРА"))
                    views.setTextViewText(R.id.tv_main_subject, json.optString("mainSubject", "Пар нет"))
                    views.setTextViewText(R.id.tv_main_cab, json.optString("mainCab", "Отдыхай"))
                    views.setTextViewText(R.id.tv_main_time, json.optString("mainTime", "— : —"))
                    views.setTextViewText(R.id.tv_day_label, json.optString("dayLabel", "Сегодня"))
                    views.setTextViewText(R.id.tv_dots, json.optString("dots", "●"))

                    val nextList = json.optJSONArray("nextList")
                    val titleIds = intArrayOf(R.id.tv_next1_title, R.id.tv_next2_title, R.id.tv_next3_title)
                    val subIds = intArrayOf(R.id.tv_next1_sub, R.id.tv_next2_sub, R.id.tv_next3_sub)

                    for (i in 0 until 3) {
                        if (nextList != null && i < nextList.length()) {
                            val item = nextList.getJSONObject(i)
                            views.setTextViewText(titleIds[i], item.optString("title", ""))
                            views.setTextViewText(subIds[i], item.optString("sub", ""))
                        } else {
                            views.setTextViewText(titleIds[i], if (i == 0) "Больше пар нет" else "")
                            views.setTextViewText(subIds[i], "")
                        }
                    }

                    // Cache last good JSON locally
                    prefs.edit().putString("last_json_$group", body).apply()
                } catch (e: Exception) {
                    views.setTextViewText(R.id.tv_status_label, "ОФФЛАЙН • ТАПНИ")
                    views.setTextViewText(R.id.tv_main_cab, "Нажми для обновления")
                }

                appWidgetManager.updateAppWidget(appWidgetId, views)
            }
        }
    }
}
