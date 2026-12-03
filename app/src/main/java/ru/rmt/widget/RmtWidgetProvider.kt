package ru.rmt.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors
import kotlin.math.ceil

class RmtWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        executor.execute {
            try {
                for (appWidgetId in appWidgetIds) {
                    fetchAndRenderSync(context, appWidgetManager, appWidgetId)
                }
            } finally {
                try {
                    pendingResult.finish()
                } catch (_: Exception) {
                }
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action != ACTION_REFRESH && action != ACTION_NEXT_PAGE && action != ACTION_PREV_PAGE) return

        val manager = AppWidgetManager.getInstance(context)
        val prefs = context.getSharedPreferences(WidgetNetworkHelper.PREFS_NAME, Context.MODE_PRIVATE)
        val singleId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        val targetIds = if (singleId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            intArrayOf(singleId)
        } else {
            manager.getAppWidgetIds(ComponentName(context, RmtWidgetProvider::class.java))
        }
        if (targetIds.isEmpty()) return

        when (action) {
            ACTION_REFRESH -> {
                val pendingResult = goAsync()
                val editor = prefs.edit()
                for (id in targetIds) editor.putInt("page_$id", 0)
                editor.apply()

                executor.execute {
                    try {
                        for (id in targetIds) {
                            fetchAndRenderSync(context, manager, id)
                        }
                    } finally {
                        try {
                            pendingResult.finish()
                        } catch (_: Exception) {
                        }
                    }
                }
            }
            ACTION_NEXT_PAGE -> {
                for (id in targetIds) {
                    val cur = prefs.getInt("page_$id", 0)
                    prefs.edit().putInt("page_$id", cur + 1).apply()
                    renderFromCacheOrPlaceholder(context, manager, id, isUpdating = false)
                }
            }
            ACTION_PREV_PAGE -> {
                for (id in targetIds) {
                    val cur = prefs.getInt("page_$id", 0)
                    prefs.edit().putInt("page_$id", cur - 1).apply()
                    renderFromCacheOrPlaceholder(context, manager, id, isUpdating = false)
                }
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "ru.rmt.widget.ACTION_REFRESH"
        const val ACTION_NEXT_PAGE = "ru.rmt.widget.ACTION_NEXT_PAGE"
        const val ACTION_PREV_PAGE = "ru.rmt.widget.ACTION_PREV_PAGE"
        private const val PAGE_SIZE = 3
        private val executor = Executors.newSingleThreadExecutor()

        fun refreshAll(context: Context) {
            val intent = Intent(context, RmtWidgetProvider::class.java).apply {
                action = ACTION_REFRESH
            }
            context.sendBroadcast(intent)
        }

        private fun fetchWidgetFast(group: String): String? {
            val endpoint = "${WidgetNetworkHelper.BASE_URL}/api/widget?group=${URLEncoder.encode(group, "UTF-8")}"
            for (attempt in 1..2) {
                var conn: HttpURLConnection? = null
                try {
                    conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 7000
                        readTimeout = 8000
                        requestMethod = "GET"
                        setRequestProperty("Cache-Control", "no-cache")
                    }
                    if (conn.responseCode == 200) {
                        return conn.inputStream.bufferedReader().use { it.readText() }
                    }
                } catch (_: Exception) {
                    if (attempt == 1) {
                        try {
                            Thread.sleep(800)
                        } catch (_: InterruptedException) {
                        }
                    }
                } finally {
                    conn?.disconnect()
                }
            }
            return null
        }

        private fun applyTheme(context: Context, views: RemoteViews) {
            val mode = WidgetNetworkHelper.resolveThemeMode(context)
            val useLight = mode == WidgetNetworkHelper.WidgetThemeMode.SYSTEM && WidgetNetworkHelper.isSystemLight(context)

            when {
                mode == WidgetNetworkHelper.WidgetThemeMode.GLASS -> {
                    views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.bg_widget_glass)
                    views.setInt(R.id.right_list_area, "setBackgroundResource", R.drawable.bg_widget_right_panel)
                }
                useLight -> {
                    views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.bg_widget_light)
                    views.setInt(R.id.right_list_area, "setBackgroundResource", R.drawable.bg_widget_right_light)
                }
                else -> {
                    views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.bg_widget_main)
                    views.setInt(R.id.right_list_area, "setBackgroundResource", R.drawable.bg_widget_right_panel)
                }
            }

            val primaryText = if (useLight) Color.parseColor("#0F172A") else Color.WHITE
            val secondaryText = if (useLight) Color.parseColor("#475569") else Color.parseColor("#CBD5E1")
            val mutedText = if (useLight) Color.parseColor("#64748B") else Color.parseColor("#94A3B8")

            views.setTextColor(R.id.tv_main_subject, primaryText)
            views.setTextColor(R.id.tv_main_time, primaryText)
            views.setTextColor(R.id.tv_day_label, secondaryText)
            views.setTextColor(R.id.tv_list_header, secondaryText)
            views.setTextColor(R.id.tv_group_badge, mutedText)
            views.setTextColor(R.id.tv_next1_title, primaryText)
            views.setTextColor(R.id.tv_next2_title, primaryText)
            views.setTextColor(R.id.tv_next3_title, primaryText)
            views.setTextColor(R.id.tv_next1_sub, mutedText)
            views.setTextColor(R.id.tv_next2_sub, mutedText)
            views.setTextColor(R.id.tv_next3_sub, mutedText)
        }

        private fun fetchAndRenderSync(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val prefs = context.getSharedPreferences(WidgetNetworkHelper.PREFS_NAME, Context.MODE_PRIVATE)
            val group = prefs.getString("group", "АТ-26") ?: "АТ-26"

            renderFromCacheOrPlaceholder(context, appWidgetManager, appWidgetId, isUpdating = true)

            val body = fetchWidgetFast(group)

            if (body != null) {
                prefs.edit()
                    .putString("last_json_$group", body)
                    .putBoolean("offline_$group", false)
                    .apply()
                renderFromJson(context, appWidgetManager, appWidgetId, group, body, isUpdating = false, isOffline = false)
            } else {
                prefs.edit().putBoolean("offline_$group", true).apply()
                val cached = prefs.getString("last_json_$group", null)
                if (cached != null) {
                    renderFromJson(context, appWidgetManager, appWidgetId, group, cached, isUpdating = false, isOffline = true)
                } else {
                    renderOfflineEmpty(context, appWidgetManager, appWidgetId, group)
                }
            }
        }

        private fun renderFromCacheOrPlaceholder(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            isUpdating: Boolean
        ) {
            val prefs = context.getSharedPreferences(WidgetNetworkHelper.PREFS_NAME, Context.MODE_PRIVATE)
            val group = prefs.getString("group", "АТ-26") ?: "АТ-26"
            val cached = prefs.getString("last_json_$group", null)
            val isOffline = prefs.getBoolean("offline_$group", false)

            if (cached != null) {
                renderFromJson(context, appWidgetManager, appWidgetId, group, cached, isUpdating = isUpdating, isOffline = isOffline)
            } else {
                val views = RemoteViews(context.packageName, R.layout.widget_rmt)
                applyTheme(context, views)
                views.setTextViewText(R.id.tv_group_badge, group)
                views.setTextViewText(R.id.tv_status_label, if (isUpdating) "ОБНОВЛЯЮ..." else "ОФФЛАЙН • ТАПНИ")
                views.setTextViewText(R.id.tv_main_subject, if (isUpdating) "Бужу сервер..." else "Нет связи")
                views.setTextViewText(R.id.tv_main_cab, if (isUpdating) "Подожди пару сек." else "Нажми сюда для повтора")
                views.setTextViewText(R.id.tv_main_time, "— : —")
                views.setTextViewText(R.id.tv_day_label, "Группа $group")
                views.setTextViewText(R.id.tv_dots, "●")
                views.setTextViewText(R.id.tv_next1_title, if (isUpdating) "Загружаю пары..." else "— Нет данных")
                views.setTextViewText(R.id.tv_next1_sub, "")
                views.setTextViewText(R.id.tv_next2_title, "")
                views.setTextViewText(R.id.tv_next2_sub, "")
                views.setTextViewText(R.id.tv_next3_title, "")
                views.setTextViewText(R.id.tv_next3_sub, "")
                bindClicks(context, views, appWidgetId)
                appWidgetManager.updateAppWidget(appWidgetId, views)
            }
        }

        private fun renderOfflineEmpty(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            group: String
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_rmt)
            applyTheme(context, views)
            views.setTextViewText(R.id.tv_group_badge, group)
            views.setTextViewText(R.id.tv_status_label, "ОФФЛАЙН • ТАПНИ")
            views.setTextViewText(R.id.tv_main_subject, "Сервер не ответил")
            views.setTextViewText(R.id.tv_main_cab, "Нажми слева для повтора")
            views.setTextViewText(R.id.tv_main_time, "— : —")
            views.setTextViewText(R.id.tv_day_label, "Проверь интернет")
            views.setTextViewText(R.id.tv_dots, "●")
            views.setTextViewText(R.id.tv_next1_title, "— Нет данных")
            views.setTextViewText(R.id.tv_next1_sub, "")
            views.setTextViewText(R.id.tv_next2_title, "")
            views.setTextViewText(R.id.tv_next2_sub, "")
            views.setTextViewText(R.id.tv_next3_title, "")
            views.setTextViewText(R.id.tv_next3_sub, "")
            bindClicks(context, views, appWidgetId)
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun renderFromJson(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            group: String,
            jsonStr: String,
            isUpdating: Boolean,
            isOffline: Boolean
        ) {
            val prefs = context.getSharedPreferences(WidgetNetworkHelper.PREFS_NAME, Context.MODE_PRIVATE)
            val json = JSONObject(jsonStr)
            val views = RemoteViews(context.packageName, R.layout.widget_rmt)
            applyTheme(context, views)

            val statusText = when {
                isUpdating -> "ОБНОВЛЯЮ..."
                isOffline -> "ОФФЛАЙН • ТАПНИ"
                else -> json.optString("statusLabel", "СЛЕДУЮЩАЯ ПАРА")
            }

            views.setTextViewText(R.id.tv_status_label, statusText)
            views.setTextViewText(R.id.tv_group_badge, json.optString("group", group))
            views.setTextViewText(R.id.tv_main_subject, json.optString("mainSubject", "Пар нет"))
            views.setTextViewText(
                R.id.tv_main_cab,
                if (isOffline && !isUpdating) "Нажми для обновления" else json.optString("mainCab", "Отдыхай")
            )
            views.setTextViewText(R.id.tv_main_time, json.optString("mainTime", "— : —"))
            views.setTextViewText(R.id.tv_day_label, json.optString("dayLabel", "Сегодня"))

            val nextList = json.optJSONArray("nextList") ?: JSONArray()
            val totalItems = nextList.length()
            val totalPages = if (totalItems == 0) 1 else ceil(totalItems / PAGE_SIZE.toDouble()).toInt()

            var page = prefs.getInt("page_$appWidgetId", 0)
            if (page >= totalPages) page = 0
            if (page < 0) page = totalPages - 1
            prefs.edit().putInt("page_$appWidgetId", page).apply()

            val dotsText = if (totalPages > 1) {
                (0 until totalPages).joinToString(" ") { idx -> if (idx == page) "●" else "○" }
            } else {
                json.optString("dots", "●").ifEmpty { "●" }
            }
            views.setTextViewText(R.id.tv_dots, dotsText)

            views.setTextViewText(
                R.id.tv_list_header,
                if (totalPages > 1) "ПАРЫ ${page + 1}/$totalPages" else "ДАЛЬШЕ"
            )

            val arrowsVis = if (totalPages > 1) View.VISIBLE else View.GONE
            views.setViewVisibility(R.id.btn_prev_page, arrowsVis)
            views.setViewVisibility(R.id.btn_next_page, arrowsVis)

            val titleIds = intArrayOf(R.id.tv_next1_title, R.id.tv_next2_title, R.id.tv_next3_title)
            val subIds = intArrayOf(R.id.tv_next1_sub, R.id.tv_next2_sub, R.id.tv_next3_sub)

            for (i in 0 until PAGE_SIZE) {
                val itemIndex = page * PAGE_SIZE + i
                if (itemIndex < totalItems) {
                    val item = nextList.getJSONObject(itemIndex)
                    views.setTextViewText(titleIds[i], item.optString("title", ""))
                    views.setTextViewText(subIds[i], item.optString("sub", ""))
                } else {
                    views.setTextViewText(titleIds[i], if (i == 0 && totalItems == 0) "Больше пар нет" else "")
                    views.setTextViewText(subIds[i], "")
                }
            }

            bindClicks(context, views, appWidgetId)
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun bindClicks(context: Context, views: RemoteViews, appWidgetId: Int) {
            views.setOnClickPendingIntent(
                R.id.left_refresh_area,
                makePendingIntent(context, ACTION_REFRESH, appWidgetId, 1)
            )
            views.setOnClickPendingIntent(
                R.id.btn_prev_page,
                makePendingIntent(context, ACTION_PREV_PAGE, appWidgetId, 2)
            )
            views.setOnClickPendingIntent(
                R.id.btn_next_page,
                makePendingIntent(context, ACTION_NEXT_PAGE, appWidgetId, 3)
            )
            views.setOnClickPendingIntent(
                R.id.right_list_area,
                makePendingIntent(context, ACTION_NEXT_PAGE, appWidgetId, 4)
            )
        }

        private fun makePendingIntent(
            context: Context,
            action: String,
            appWidgetId: Int,
            slot: Int
        ): PendingIntent {
            val intent = Intent(context, RmtWidgetProvider::class.java).apply {
                this.action = action
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                data = Uri.parse("rmtwidget://widget/$appWidgetId/$action/$slot")
            }
            return PendingIntent.getBroadcast(
                context,
                appWidgetId * 10 + slot,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}