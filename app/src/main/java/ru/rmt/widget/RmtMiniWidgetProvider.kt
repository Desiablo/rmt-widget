package ru.rmt.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.widget.RemoteViews
import org.json.JSONObject
import java.util.concurrent.Executors

class RmtMiniWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        executor.execute {
            try {
                for (id in appWidgetIds) {
                    updateMiniSync(context, appWidgetManager, id)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != RmtWidgetProvider.ACTION_REFRESH) return
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, RmtMiniWidgetProvider::class.java))
        if (ids.isEmpty()) return

        val pendingResult = goAsync()
        executor.execute {
            try {
                for (id in ids) {
                    updateMiniSync(context, manager, id)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private val executor = Executors.newSingleThreadExecutor()

        fun refreshAll(context: Context) {
            val intent = Intent(context, RmtMiniWidgetProvider::class.java).apply {
                action = RmtWidgetProvider.ACTION_REFRESH
            }
            context.sendBroadcast(intent)
        }

        private fun applyMiniTheme(context: Context, views: RemoteViews) {
            val mode = WidgetNetworkHelper.resolveThemeMode(context)
            val useLight = mode == WidgetNetworkHelper.WidgetThemeMode.SYSTEM && WidgetNetworkHelper.isSystemLight(context)

            when {
                mode == WidgetNetworkHelper.WidgetThemeMode.GLASS -> {
                    views.setInt(R.id.mini_widget_root, "setBackgroundResource", R.drawable.bg_widget_glass)
                }
                useLight -> {
                    views.setInt(R.id.mini_widget_root, "setBackgroundResource", R.drawable.bg_widget_light)
                }
                else -> {
                    views.setInt(R.id.mini_widget_root, "setBackgroundResource", R.drawable.bg_widget_main)
                }
            }

            views.setTextColor(R.id.tv_mini_subject, if (useLight) Color.parseColor("#0F172A") else Color.WHITE)
            views.setTextColor(R.id.tv_mini_time, if (useLight) Color.parseColor("#475569") else Color.parseColor("#CBD5E1"))
        }

        private fun updateMiniSync(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val prefs = context.getSharedPreferences(WidgetNetworkHelper.PREFS_NAME, Context.MODE_PRIVATE)
            val group = prefs.getString("group", "АТ-26") ?: "АТ-26"

            val body = WidgetNetworkHelper.fetchWidgetJsonWithRetry(group)
                ?: prefs.getString("last_json_$group", null)

            val views = RemoteViews(context.packageName, R.layout.widget_rmt_mini)
            applyMiniTheme(context, views)

            if (body != null) {
                prefs.edit().putString("last_json_$group", body).apply()
                val json = JSONObject(body)
                val st = json.optString("statusLabel", "ПАРА")
                views.setTextViewText(R.id.tv_mini_status, "$st • $group")
                views.setTextViewText(R.id.tv_mini_cab, json.optString("mainCab", "РМТ"))
                views.setTextViewText(R.id.tv_mini_subject, json.optString("mainSubject", "Пар нет"))
                val time = json.optString("mainTime", "— : —")
                val day = json.optString("dayLabel", "Сегодня")
                views.setTextViewText(R.id.tv_mini_time, "$time • $day")
            } else {
                views.setTextViewText(R.id.tv_mini_status, "ОФФЛАЙН • $group")
                views.setTextViewText(R.id.tv_mini_cab, "Тапни")
                views.setTextViewText(R.id.tv_mini_subject, "Нет связи с сервером")
                views.setTextViewText(R.id.tv_mini_time, "Нажми для повтора")
            }

            val refreshIntent = Intent(context, RmtMiniWidgetProvider::class.java).apply {
                action = RmtWidgetProvider.ACTION_REFRESH
                data = Uri.parse("rmtwidget://mini/$appWidgetId")
            }
            val pi = PendingIntent.getBroadcast(
                context,
                9000 + appWidgetId,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.mini_widget_root, pi)
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
