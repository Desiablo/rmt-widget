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
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import kotlin.math.ceil

class RmtTeacherWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (id in appWidgetIds) {
            renderTeacherWidget(context, appWidgetManager, id, isUpdating = true)
        }
        WidgetUpdateWorker.enqueueRefresh(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action != ACTION_REFRESH &&
            action != ACTION_NEXT_PAGE &&
            action != ACTION_PREV_PAGE &&
            action != ACTION_TOGGLE_DAY
        ) return

        val manager = AppWidgetManager.getInstance(context)
        val prefs = context.getSharedPreferences(WidgetNetworkHelper.PREFS_NAME, Context.MODE_PRIVATE)
        val singleId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        val targetIds = if (singleId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            intArrayOf(singleId)
        } else {
            manager.getAppWidgetIds(ComponentName(context, RmtTeacherWidgetProvider::class.java))
        }
        if (targetIds.isEmpty()) return

        when (action) {
            ACTION_REFRESH -> {
                val editor = prefs.edit()
                for (id in targetIds) editor.putInt("tpage_$id", 0)
                editor.apply()
                for (id in targetIds) renderTeacherWidget(context, manager, id, isUpdating = true)
                WidgetUpdateWorker.enqueueRefresh(context)
            }
            ACTION_NEXT_PAGE -> {
                for (id in targetIds) {
                    val cur = prefs.getInt("tpage_$id", 0)
                    prefs.edit().putInt("tpage_$id", cur + 1).apply()
                    renderTeacherWidget(context, manager, id, isUpdating = false)
                }
            }
            ACTION_PREV_PAGE -> {
                for (id in targetIds) {
                    val cur = prefs.getInt("tpage_$id", 0)
                    prefs.edit().putInt("tpage_$id", cur - 1).apply()
                    renderTeacherWidget(context, manager, id, isUpdating = false)
                }
            }
            ACTION_TOGGLE_DAY -> {
                for (id in targetIds) {
                    val current = prefs.getString("tday_$id", "auto") ?: "auto"
                    val effectiveCurrent = if (current == "auto") {
                        val cal = Calendar.getInstance()
                        val mins = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
                        if (cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY || mins >= 17 * 60 + 30) "tomorrow" else "today"
                    } else current
                    val nextDay = if (effectiveCurrent == "today") "tomorrow" else "today"
                    prefs.edit()
                        .putString("tday_$id", nextDay)
                        .putInt("tpage_$id", 0)
                        .apply()
                    renderTeacherWidget(context, manager, id, isUpdating = false)
                }
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "ru.rmt.widget.ACTION_TEACHER_REFRESH"
        const val ACTION_NEXT_PAGE = "ru.rmt.widget.ACTION_TEACHER_NEXT_PAGE"
        const val ACTION_PREV_PAGE = "ru.rmt.widget.ACTION_TEACHER_PREV_PAGE"
        const val ACTION_TOGGLE_DAY = "ru.rmt.widget.ACTION_TEACHER_TOGGLE_DAY"
        private const val PAGE_SIZE = 3

        fun renderAll(context: Context, isUpdating: Boolean) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, RmtTeacherWidgetProvider::class.java))
            for (id in ids) {
                renderTeacherWidget(context, manager, id, isUpdating = isUpdating)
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
                    views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.bg_widget_liquid_glass)
                    views.setInt(R.id.right_list_area, "setBackgroundResource", R.drawable.bg_widget_liquid_glass_panel)
                    accentColor = Color.parseColor("#60A5FA")
                }
                WidgetNetworkHelper.WidgetThemeMode.GLASS -> {
                    views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.bg_widget_glass)
                    views.setInt(R.id.right_list_area, "setBackgroundResource", R.drawable.bg_widget_right_panel)
                }
                WidgetNetworkHelper.WidgetThemeMode.AMOLED -> {
                    views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.bg_widget_amoled)
                    views.setInt(R.id.right_list_area, "setBackgroundResource", R.drawable.bg_widget_amoled_panel)
                }
                WidgetNetworkHelper.WidgetThemeMode.CLEAR -> {
                    views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.bg_widget_clear)
                    views.setInt(R.id.right_list_area, "setBackgroundResource", R.drawable.bg_widget_clear_panel)
                }
                WidgetNetworkHelper.WidgetThemeMode.MATERIAL_YOU -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val bgRes = if (isLight) android.R.color.system_neutral1_50 else android.R.color.system_neutral1_900
                        val panelRes = if (isLight) android.R.color.system_neutral2_100 else android.R.color.system_neutral2_800
                        val accRes = if (isLight) android.R.color.system_accent1_600 else android.R.color.system_accent1_200
                        views.setInt(R.id.widget_root, "setBackgroundColor", ContextCompat.getColor(context, bgRes))
                        views.setInt(R.id.right_list_area, "setBackgroundColor", ContextCompat.getColor(context, panelRes))
                        accentColor = ContextCompat.getColor(context, accRes)
                    } else {
                        views.setInt(R.id.widget_root, "setBackgroundResource", if (isLight) R.drawable.bg_widget_light else R.drawable.bg_widget_material)
                        views.setInt(R.id.right_list_area, "setBackgroundResource", if (isLight) R.drawable.bg_widget_right_light else R.drawable.bg_widget_material_panel)
                    }
                }
                WidgetNetworkHelper.WidgetThemeMode.SYSTEM -> {
                    if (useLight) {
                        views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.bg_widget_light)
                        views.setInt(R.id.right_list_area, "setBackgroundResource", R.drawable.bg_widget_right_light)
                    } else {
                        views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.bg_widget_main)
                        views.setInt(R.id.right_list_area, "setBackgroundResource", R.drawable.bg_widget_right_panel)
                    }
                }
                else -> {
                    views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.bg_widget_main)
                    views.setInt(R.id.right_list_area, "setBackgroundResource", R.drawable.bg_widget_right_panel)
                }
            }

            val primaryText = if (useLight) Color.parseColor("#0F172A") else Color.WHITE
            val secondaryText = if (useLight) Color.parseColor("#475569") else Color.parseColor("#CBD5E1")
            val mutedText = if (useLight) Color.parseColor("#64748B") else Color.parseColor("#94A3B8")

            views.setTextColor(R.id.tv_status_label, accentColor)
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

        fun renderTeacherWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            isUpdating: Boolean
        ) {
            val prefs = context.getSharedPreferences(WidgetNetworkHelper.PREFS_NAME, Context.MODE_PRIVATE)
            val teacherName = prefs.getString("selected_teacher", null)?.trim().orEmpty()
            val teacherInfo = RmtStaticData.findTeacherByNameOrSurname(teacherName)
            val shortLabel = teacherInfo?.shortName ?: teacherName.ifEmpty { "Преподаватель" }
            val dayKey = prefs.getString("tday_$appWidgetId", "auto") ?: "auto"

            val views = RemoteViews(context.packageName, R.layout.widget_rmt)
            applyTheme(context, views)

            val teacherCache = if (teacherName.isNotEmpty()) prefs.getString("cached_teacher_$teacherName", null) else null
            val payload = if (teacherCache != null) {
                WidgetNetworkHelper.buildTeacherWidgetPayloadFromSchedule(teacherCache, shortLabel, dayKey)
            } else {
                val group = prefs.getString("group", "АТ-26") ?: "АТ-26"
                RmtWidgetProvider.buildTeacherWidgetPayload(context, group, dayKey)
            }

            if (payload != null) {
                val statusText = if (isUpdating) "ОБНОВЛЯЮ..." else payload.optString("statusLabel", "СЛЕДУЮЩАЯ ПАРА")
                views.setTextViewText(R.id.tv_status_label, statusText)
                views.setTextViewText(R.id.tv_group_badge, shortLabel)
                views.setTextViewText(R.id.tv_main_subject, payload.optString("mainSubject", "Пар нет"))
                views.setTextViewText(R.id.tv_main_cab, payload.optString("mainCab", "РМТ"))
                views.setTextViewText(R.id.tv_main_time, payload.optString("mainTime", "— : —"))
                views.setTextViewText(R.id.tv_day_label, payload.optString("dayLabel", "Сегодня"))
                val effectiveDay = payload.optString("dayKey", "today")
                views.setTextViewText(R.id.tv_day_toggle, if (effectiveDay == "tomorrow") "⇄ Сегодня" else "⇄ Завтра")

                val nextList = payload.optJSONArray("nextList") ?: JSONArray()
                val totalItems = nextList.length()
                val totalPages = if (totalItems == 0) 1 else ceil(totalItems / PAGE_SIZE.toDouble()).toInt()
                var page = prefs.getInt("tpage_$appWidgetId", 0)
                if (page >= totalPages) page = 0
                if (page < 0) page = totalPages - 1
                prefs.edit().putInt("tpage_$appWidgetId", page).apply()

                views.setTextViewText(
                    R.id.tv_dots,
                    if (totalPages > 1) (0 until totalPages).joinToString(" ") { if (it == page) "●" else "○" } else "●"
                )
                views.setTextViewText(R.id.tv_list_header, if (totalPages > 1) "ПАРЫ ${page + 1}/$totalPages" else "ДАЛЬШЕ")
                val arrowsVis = if (totalPages > 1) View.VISIBLE else View.GONE
                views.setViewVisibility(R.id.btn_prev_page, arrowsVis)
                views.setViewVisibility(R.id.btn_next_page, arrowsVis)

                val titleIds = intArrayOf(R.id.tv_next1_title, R.id.tv_next2_title, R.id.tv_next3_title)
                val subIds = intArrayOf(R.id.tv_next1_sub, R.id.tv_next2_sub, R.id.tv_next3_sub)
                for (i in 0 until PAGE_SIZE) {
                    val idx = page * PAGE_SIZE + i
                    if (idx < totalItems) {
                        val item = nextList.getJSONObject(idx)
                        views.setTextViewText(titleIds[i], item.optString("title", ""))
                        views.setTextViewText(subIds[i], item.optString("sub", ""))
                    } else {
                        views.setTextViewText(titleIds[i], if (i == 0 && totalItems == 0) "Больше пар нет" else "")
                        views.setTextViewText(subIds[i], "")
                    }
                }
            } else {
                views.setTextViewText(R.id.tv_status_label, if (isUpdating) "ОБНОВЛЯЮ..." else "ПРЕПОДАВАТЕЛЬ")
                views.setTextViewText(R.id.tv_group_badge, shortLabel)
                views.setTextViewText(R.id.tv_main_subject, if (teacherName.isEmpty()) "Выбери преподавателя" else "Нет данных")
                views.setTextViewText(R.id.tv_main_cab, "В приложении")
                views.setTextViewText(R.id.tv_main_time, "— : —")
                views.setTextViewText(R.id.tv_day_label, "Преподаватель")
                views.setTextViewText(R.id.tv_day_toggle, "⇄ Завтра")
                views.setTextViewText(R.id.tv_dots, "●")
                views.setTextViewText(R.id.tv_next1_title, if (isUpdating) "Загружаю пары..." else "— Нет данных")
                views.setTextViewText(R.id.tv_next1_sub, "")
                views.setTextViewText(R.id.tv_next2_title, "")
                views.setTextViewText(R.id.tv_next2_sub, "")
                views.setTextViewText(R.id.tv_next3_title, "")
                views.setTextViewText(R.id.tv_next3_sub, "")
            }

            bindClicks(context, views, appWidgetId)
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun bindClicks(context: Context, views: RemoteViews, appWidgetId: Int) {
            views.setOnClickPendingIntent(R.id.left_refresh_area, makePendingIntent(context, ACTION_REFRESH, appWidgetId, 1))
            views.setOnClickPendingIntent(R.id.btn_prev_page, makePendingIntent(context, ACTION_PREV_PAGE, appWidgetId, 2))
            views.setOnClickPendingIntent(R.id.btn_next_page, makePendingIntent(context, ACTION_NEXT_PAGE, appWidgetId, 3))
            views.setOnClickPendingIntent(R.id.right_list_area, makePendingIntent(context, ACTION_NEXT_PAGE, appWidgetId, 4))
            views.setOnClickPendingIntent(R.id.tv_day_toggle, makePendingIntent(context, ACTION_TOGGLE_DAY, appWidgetId, 5))
        }

        private fun makePendingIntent(context: Context, action: String, appWidgetId: Int, slot: Int): PendingIntent {
            val intent = Intent(context, RmtTeacherWidgetProvider::class.java).apply {
                this.action = action
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                data = Uri.parse("rmtwidget://teacher/$appWidgetId/$action/$slot")
            }
            return PendingIntent.getBroadcast(
                context,
                12000 + appWidgetId * 10 + slot,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
