package ru.rmt.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import org.json.JSONObject

class RmtMiniWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (id in appWidgetIds) {
            renderMiniWidget(context, appWidgetManager, id, isUpdating = true)
        }
        WidgetUpdateWorker.enqueueRefresh(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != RmtWidgetProvider.ACTION_REFRESH) return
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, RmtMiniWidgetProvider::class.java))
        if (ids.isEmpty()) return

        for (id in ids) {
            renderMiniWidget(context, manager, id, isUpdating = true)
        }
        WidgetUpdateWorker.enqueueRefresh(context)
    }

    companion object {
        fun renderAll(context: Context, isUpdating: Boolean) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, RmtMiniWidgetProvider::class.java))
            for (id in ids) {
                renderMiniWidget(context, manager, id, isUpdating = isUpdating)
            }
        }

        fun refreshAll(context: Context) {
            renderAll(context, isUpdating = true)
            WidgetUpdateWorker.enqueueRefresh(context)
        }

        private fun applyMiniTheme(context: Context, views: RemoteViews) {
            val mode = WidgetNetworkHelper.resolveThemeMode(context)
            val isLight = WidgetNetworkHelper.isSystemLight(context)
            val useLight = (mode == WidgetNetworkHelper.WidgetThemeMode.SYSTEM ||
                mode == WidgetNetworkHelper.WidgetThemeMode.MATERIAL_YOU) && isLight

            var accentColor = Color.parseColor("#D91E36")

            when (mode) {
                WidgetNetworkHelper.WidgetThemeMode.LIQUID_GLASS -> {
                    views.setInt(R.id.mini_widget_root, "setBackgroundResource", R.drawable.bg_widget_liquid_glass)
                    accentColor = Color.parseColor("#60A5FA")
                }
                WidgetNetworkHelper.WidgetThemeMode.GLASS -> {
                    views.setInt(R.id.mini_widget_root, "setBackgroundResource", R.drawable.bg_widget_glass)
                }
                WidgetNetworkHelper.WidgetThemeMode.AMOLED -> {
                    views.setInt(R.id.mini_widget_root, "setBackgroundResource", R.drawable.bg_widget_amoled)
                }
                WidgetNetworkHelper.WidgetThemeMode.CLEAR -> {
                    views.setInt(R.id.mini_widget_root, "setBackgroundResource", R.drawable.bg_widget_clear)
                }
                WidgetNetworkHelper.WidgetThemeMode.MATERIAL_YOU -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val bgRes = if (isLight) android.R.color.system_neutral1_50 else android.R.color.system_neutral1_900
                        val accRes = if (isLight) android.R.color.system_accent1_600 else android.R.color.system_accent1_200
                        views.setInt(R.id.mini_widget_root, "setBackgroundColor", ContextCompat.getColor(context, bgRes))
                        accentColor = ContextCompat.getColor(context, accRes)
                    } else {
                        views.setInt(R.id.mini_widget_root, "setBackgroundResource", if (isLight) R.drawable.bg_widget_light else R.drawable.bg_widget_material)
                    }
                }
                WidgetNetworkHelper.WidgetThemeMode.SYSTEM -> {
                    if (useLight) {
                        views.setInt(R.id.mini_widget_root, "setBackgroundResource", R.drawable.bg_widget_light)
                    } else {
                        views.setInt(R.id.mini_widget_root, "setBackgroundResource", R.drawable.bg_widget_main)
                    }
                }
                else -> {
                    views.setInt(R.id.mini_widget_root, "setBackgroundResource", R.drawable.bg_widget_main)
                }
            }

            views.setTextColor(R.id.tv_mini_status, accentColor)
            views.setTextColor(R.id.tv_mini_subject, if (useLight) Color.parseColor("#0F172A") else Color.WHITE)
            views.setTextColor(R.id.tv_mini_time, if (useLight) Color.parseColor("#475569") else Color.parseColor("#CBD5E1"))
        }

        fun renderMiniWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            isUpdating: Boolean
        ) {
            val prefs = context.getSharedPreferences(WidgetNetworkHelper.PREFS_NAME, Context.MODE_PRIVATE)
            val group = prefs.getString("group", "АТ-26") ?: "АТ-26"
            val teacherPayload = RmtWidgetProvider.buildTeacherWidgetPayload(context, group)
            val body = teacherPayload?.toString() ?: prefs.getString("last_json_$group", null)
            val isOffline = if (teacherPayload != null) false else prefs.getBoolean("offline_$group", false)

            val views = RemoteViews(context.packageName, R.layout.widget_rmt_mini)
            applyMiniTheme(context, views)

            if (body != null) {
                val json = JSONObject(body)
                val st = when {
                    isUpdating -> "ОБНОВЛЯЮ"
                    isOffline -> "ОФФЛАЙН"
                    else -> json.optString("statusLabel", "ПАРА")
                }
                val badge = json.optString("group", group)
                views.setTextViewText(R.id.tv_mini_status, "$st • $badge")
                views.setTextViewText(R.id.tv_mini_cab, json.optString("mainCab", "РМТ"))
                views.setTextViewText(R.id.tv_mini_subject, json.optString("mainSubject", "Пар нет"))
                val time = json.optString("mainTime", "— : —")
                val day = json.optString("dayLabel", "Сегодня")
                views.setTextViewText(R.id.tv_mini_time, "$time • $day")
            } else {
                views.setTextViewText(R.id.tv_mini_status, if (isUpdating) "ОБНОВЛЯЮ • $group" else "ОФФЛАЙН • $group")
                views.setTextViewText(R.id.tv_mini_cab, if (isUpdating) "..." else "Тапни")
                views.setTextViewText(R.id.tv_mini_subject, if (isUpdating) "Бужу сервер..." else "Нет связи с сервером")
                views.setTextViewText(R.id.tv_mini_time, if (isUpdating) "Подожди пару сек." else "Нажми для повтора")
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
