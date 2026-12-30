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

class RmtTeacherStripWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (id in appWidgetIds) {
            renderTeacherStripWidget(context, appWidgetManager, id, isUpdating = true)
        }
        WidgetUpdateWorker.enqueueRefresh(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != RmtTeacherWidgetProvider.ACTION_REFRESH) return
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, RmtTeacherStripWidgetProvider::class.java))
        if (ids.isEmpty()) return
        for (id in ids) renderTeacherStripWidget(context, manager, id, isUpdating = true)
        WidgetUpdateWorker.enqueueRefresh(context)
    }

    companion object {
        fun renderAll(context: Context, isUpdating: Boolean) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, RmtTeacherStripWidgetProvider::class.java))
            for (id in ids) {
                renderTeacherStripWidget(context, manager, id, isUpdating = isUpdating)
            }
        }

        private fun applyTheme(context: Context, views: RemoteViews) {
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
                    views.setInt(R.id.strip_widget_root, "setBackgroundResource", if (useLight) R.drawable.bg_widget_light else R.drawable.bg_widget_main)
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

        fun renderTeacherStripWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            isUpdating: Boolean
        ) {
            val prefs = context.getSharedPreferences(WidgetNetworkHelper.PREFS_NAME, Context.MODE_PRIVATE)
            val teacherName = prefs.getString("selected_teacher", null)?.trim().orEmpty()
            val teacherInfo = RmtStaticData.findTeacherByNameOrSurname(teacherName)
            val shortLabel = teacherInfo?.shortName ?: teacherName.ifEmpty { "Преподаватель" }

            val views = RemoteViews(context.packageName, R.layout.widget_rmt_strip)
            applyTheme(context, views)

            val teacherCache = if (teacherName.isNotEmpty()) prefs.getString("cached_teacher_$teacherName", null) else null
            val payload = if (teacherCache != null) {
                WidgetNetworkHelper.buildTeacherWidgetPayloadFromSchedule(teacherCache, shortLabel, "auto")
            } else {
                val group = prefs.getString("group", "АТ-26") ?: "АТ-26"
                RmtWidgetProvider.buildTeacherWidgetPayload(context, group, "today")
            }

            if (payload != null) {
                val st = if (isUpdating) "ОБНОВЛЯЮ" else payload.optString("statusLabel", "СЛЕДУЮЩАЯ")
                val fullTime = payload.optString("mainTime", "— : —")
                val startOnly = fullTime.substringBefore("–").substringBefore("-").trim().ifEmpty { "—:—" }
                views.setTextViewText(R.id.tv_strip_time, startOnly)
                views.setTextViewText(R.id.tv_strip_status, "$st • $shortLabel")
                views.setTextViewText(R.id.tv_strip_subject, payload.optString("mainSubject", "Пар нет"))
                views.setTextViewText(R.id.tv_strip_cab, payload.optString("mainCab", "РМТ"))
            } else {
                views.setTextViewText(R.id.tv_strip_time, "—:—")
                views.setTextViewText(R.id.tv_strip_status, "$shortLabel")
                views.setTextViewText(R.id.tv_strip_subject, if (teacherName.isEmpty()) "Выбери преподавателя" else "Тапни для обновления")
                views.setTextViewText(R.id.tv_strip_cab, "РМТ")
            }

            val refreshIntent = Intent(context, RmtTeacherStripWidgetProvider::class.java).apply {
                action = RmtTeacherWidgetProvider.ACTION_REFRESH
                data = Uri.parse("rmtwidget://teacher-strip/$appWidgetId")
            }
            val pi = PendingIntent.getBroadcast(
                context,
                13000 + appWidgetId,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.strip_widget_root, pi)
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
