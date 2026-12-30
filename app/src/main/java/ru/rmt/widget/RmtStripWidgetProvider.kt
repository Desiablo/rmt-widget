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

class RmtStripWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (id in appWidgetIds) {
            renderStripWidget(context, appWidgetManager, id, isUpdating = true)
        }
        WidgetUpdateWorker.enqueueRefresh(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != RmtWidgetProvider.ACTION_REFRESH) return
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, RmtStripWidgetProvider::class.java))
        if (ids.isEmpty()) return

        for (id in ids) {
            renderStripWidget(context, manager, id, isUpdating = true)
        }
        WidgetUpdateWorker.enqueueRefresh(context)
    }

    companion object {
        fun renderAll(context: Context, isUpdating: Boolean) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, RmtStripWidgetProvider::class.java))
            for (id in ids) {
                renderStripWidget(context, manager, id, isUpdating = isUpdating)
            }
        }

        fun refreshAll(context: Context) {
            renderAll(context, isUpdating = true)
            WidgetUpdateWorker.enqueueRefresh(context)
        }

        private fun applyStripTheme(context: Context, views: RemoteViews) {
            val mode = WidgetNetworkHelper.resolveThemeMode(context)
            val isLight = WidgetNetworkHelper.isSystemLight(context)
            val useLight = (mode == WidgetNetworkHelper.WidgetThemeMode.SYSTEM ||
                mode == WidgetNetworkHelper.WidgetThemeMode.MATERIAL_YOU) && isLight

            var accentColor = Color.parseColor("#D91E36")

            when (mode) {
                WidgetNetworkHelper.WidgetThemeMode.LIQUID_GLASS -> {
                    views.setInt(R.id.strip_widget_root, "setBackgroundResource", R.drawable.bg_widget_liquid_glass)
                    accentColor = Color.parseColor("#60A5FA")
                }
                WidgetNetworkHelper.WidgetThemeMode.GLASS -> {
                    views.setInt(R.id.strip_widget_root, "setBackgroundResource", R.drawable.bg_widget_glass)
                }
                WidgetNetworkHelper.WidgetThemeMode.AMOLED -> {
                    views.setInt(R.id.strip_widget_root, "setBackgroundResource", R.drawable.bg_widget_amoled)
                }
                WidgetNetworkHelper.WidgetThemeMode.CLEAR -> {
                    views.setInt(R.id.strip_widget_root, "setBackgroundResource", R.drawable.bg_widget_clear)
                }
                WidgetNetworkHelper.WidgetThemeMode.MATERIAL_YOU -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val bgRes = if (isLight) android.R.color.system_neutral1_50 else android.R.color.system_neutral1_900
                        val accRes = if (isLight) android.R.color.system_accent1_600 else android.R.color.system_accent1_200
                        views.setInt(R.id.strip_widget_root, "setBackgroundColor", ContextCompat.getColor(context, bgRes))
                        accentColor = ContextCompat.getColor(context, accRes)
                    } else {
                        views.setInt(R.id.strip_widget_root, "setBackgroundResource", if (isLight) R.drawable.bg_widget_light else R.drawable.bg_widget_material)
                    }
                }
                WidgetNetworkHelper.WidgetThemeMode.SYSTEM -> {
                    if (useLight) {
                        views.setInt(R.id.strip_widget_root, "setBackgroundResource", R.drawable.bg_widget_light)
                    } else {
                        views.setInt(R.id.strip_widget_root, "setBackgroundResource", R.drawable.bg_widget_main)
                    }
                }
                else -> {
                    views.setInt(R.id.strip_widget_root, "setBackgroundResource", R.drawable.bg_widget_main)
                }
            }

            val primaryText = if (useLight) Color.parseColor("#0F172A") else Color.WHITE
            views.setTextColor(R.id.tv_strip_status, accentColor)
            views.setTextColor(R.id.tv_strip_subject, primaryText)
            views.setTextColor(R.id.tv_strip_time, primaryText)
        }

        fun renderStripWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            isUpdating: Boolean
        ) {
            val prefs = context.getSharedPreferences(WidgetNetworkHelper.PREFS_NAME, Context.MODE_PRIVATE)
            val group = prefs.getString("group", "АТ-26") ?: "АТ-26"
            val teacherPayload = RmtWidgetProvider.buildTeacherWidgetPayload(context, group, "today")
            val body = teacherPayload?.toString() ?: prefs.getString("last_json_$group", null)
            val isOffline = if (teacherPayload != null) false else prefs.getBoolean("offline_$group", false)

            val views = RemoteViews(context.packageName, R.layout.widget_rmt_strip)
            applyStripTheme(context, views)

            if (body != null) {
                val json = JSONObject(body)
                val st = when {
                    isUpdating -> "ОБНОВЛЯЮ"
                    isOffline -> "ОФФЛАЙН"
                    else -> json.optString("statusLabel", "СЛЕДУЮЩАЯ")
                }
                val badge = json.optString("group", group)
                val fullTime = json.optString("mainTime", "— : —")
                val startOnly = fullTime.substringBefore("–").substringBefore("-").trim().ifEmpty { "—:—" }

                views.setTextViewText(R.id.tv_strip_time, startOnly)
                views.setTextViewText(R.id.tv_strip_status, "$st • $badge")
                views.setTextViewText(R.id.tv_strip_subject, json.optString("mainSubject", "Пар нет"))
                views.setTextViewText(R.id.tv_strip_cab, json.optString("mainCab", "РМТ"))
            } else {
                views.setTextViewText(R.id.tv_strip_time, "—:—")
                views.setTextViewText(R.id.tv_strip_status, if (isUpdating) "ОБНОВЛЯЮ • $group" else "ОФФЛАЙН • $group")
                views.setTextViewText(R.id.tv_strip_subject, if (isUpdating) "Загружаю пару..." else "Тапни для обновления")
                views.setTextViewText(R.id.tv_strip_cab, "РМТ")
            }

            val refreshIntent = Intent(context, RmtStripWidgetProvider::class.java).apply {
                action = RmtWidgetProvider.ACTION_REFRESH
                data = Uri.parse("rmtwidget://strip/$appWidgetId")
            }
            val pi = PendingIntent.getBroadcast(
                context,
                9500 + appWidgetId,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.strip_widget_root, pi)
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
