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

class RmtWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (id in appWidgetIds) {
            renderWidget(context, appWidgetManager, id, isUpdating = true)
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
            manager.getAppWidgetIds(ComponentName(context, RmtWidgetProvider::class.java))
        }
        if (targetIds.isEmpty()) return

        when (action) {
            ACTION_REFRESH -> {
                val editor = prefs.edit()
                for (id in targetIds) editor.putInt("page_$id", 0)
                editor.apply()

                for (id in targetIds) {
                    renderWidget(context, manager, id, isUpdating = true)
                }
                WidgetUpdateWorker.enqueueRefresh(context)
            }
            ACTION_NEXT_PAGE -> {
                for (id in targetIds) {
                    val cur = prefs.getInt("page_$id", 0)
                    prefs.edit().putInt("page_$id", cur + 1).apply()
                    renderWidget(context, manager, id, isUpdating = false)
                }
            }
            ACTION_PREV_PAGE -> {
                for (id in targetIds) {
                    val cur = prefs.getInt("page_$id", 0)
                    prefs.edit().putInt("page_$id", cur - 1).apply()
                    renderWidget(context, manager, id, isUpdating = false)
                }
            }
            ACTION_TOGGLE_DAY -> {
                for (id in targetIds) {
                    val current = prefs.getString("day_$id", "auto") ?: "auto"
                    val effectiveCurrent = if (current == "auto") {
                        val cal = Calendar.getInstance()
                        val mins = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
                        if (cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY || mins >= 17 * 60 + 30) "tomorrow" else "today"
                    } else {
                        current
                    }
                    val nextDay = if (effectiveCurrent == "today") "tomorrow" else "today"
                    prefs.edit()
                        .putString("day_$id", nextDay)
                        .putInt("page_$id", 0)
                        .apply()
                    renderWidget(context, manager, id, isUpdating = false)
                }
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "ru.rmt.widget.ACTION_REFRESH"
        const val ACTION_NEXT_PAGE = "ru.rmt.widget.ACTION_NEXT_PAGE"
        const val ACTION_PREV_PAGE = "ru.rmt.widget.ACTION_PREV_PAGE"
        const val ACTION_TOGGLE_DAY = "ru.rmt.widget.ACTION_TOGGLE_DAY"
        private const val PAGE_SIZE = 3

        fun renderAll(context: Context, isUpdating: Boolean) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, RmtWidgetProvider::class.java))
            for (id in ids) {
                renderWidget(context, manager, id, isUpdating = isUpdating)
            }
        }

        fun refreshAll(context: Context) {
            renderAll(context, isUpdating = true)
            WidgetUpdateWorker.enqueueRefresh(context)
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

        fun buildTeacherWidgetPayload(context: Context, group: String, dayKey: String = "today"): JSONObject? {
            val prefs = context.getSharedPreferences(WidgetNetworkHelper.PREFS_NAME, Context.MODE_PRIVATE)
            if (prefs.getString("user_role", "student") != "teacher") return null
            val teacher = RmtStaticData.findTeacherByNameOrSurname(prefs.getString("selected_teacher", null))
                ?: RmtStaticData.TEACHERS.firstOrNull() ?: return null

            val appDataStr = prefs.getString("cached_app_data_$group", null) ?: return null
            val appData = try { JSONObject(appDataStr) } catch (_: Exception) { return null }
            val resolvedDay = if (dayKey == "tomorrow") "tomorrow" else "today"
            val lessons = RmtStaticData.collectTeacherLessonsForDay(appData, teacher.surname, resolvedDay)

            val cal = Calendar.getInstance()
            val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            var activeIdx = -1
            var nextIdx = -1

            for (i in lessons.indices) {
                val item = lessons[i]
                val s = parseMins(item.optString("timeStart", ""))
                val e = parseMins(item.optString("timeEnd", ""))
                if (s != null && e != null) {
                    if (nowMin in s until e && activeIdx == -1) activeIdx = i
                    else if (nowMin < s && nextIdx == -1) nextIdx = i
                }
            }

            val focusIdx = when {
                activeIdx != -1 -> activeIdx
                nextIdx != -1 -> nextIdx
                lessons.isNotEmpty() -> 0
                else -> -1
            }

            val statusLabel = when {
                focusIdx == -1 -> "ОКОН НЕТ"
                activeIdx == focusIdx -> "ИДЁТ ПАРА"
                else -> "СЛЕДУЮЩАЯ ПАРА"
            }

            val mainItem = if (focusIdx != -1) lessons[focusIdx] else null
            val mainSubject = mainItem?.optString("title", "Пар нет") ?: "Пар нет"
            val mainCab = mainItem?.optString("cab", "")?.takeIf { it.isNotEmpty() } ?: teacher.shortName
            val mainTime = mainItem?.let {
                val ts = it.optString("timeStart", "")
                val te = it.optString("timeEnd", "")
                if (ts.isNotEmpty() && te.isNotEmpty()) "$ts – $te" else "— : —"
            } ?: "— : —"

            val nextListArr = JSONArray()
            for (i in lessons.indices) {
                if (i == focusIdx) continue
                val it = lessons[i]
                val num = it.optInt("num", 0)
                val ts = it.optString("timeStart", "")
                val te = it.optString("timeEnd", "")
                val cab = it.optString("cab", "")
                val subLine = buildList {
                    if (num > 0) add("$num пара")
                    if (ts.isNotEmpty() && te.isNotEmpty()) add("$ts–$te")
                    if (cab.isNotEmpty()) add(cab)
                }.joinToString(" • ")

                nextListArr.put(
                    JSONObject()
                        .put("title", it.optString("title", ""))
                        .put("sub", subLine)
                )
            }

            return JSONObject()
                .put("statusLabel", statusLabel)
                .put("group", teacher.shortName)
                .put("dayKey", resolvedDay)
                .put("mainSubject", mainSubject)
                .put("mainCab", mainCab)
                .put("mainTime", mainTime)
                .put("dayLabel", if (resolvedDay == "tomorrow") "Завтра • ${teacher.surname}" else "Сегодня • ${teacher.surname}")
                .put("nextList", nextListArr)
        }

        private fun parseMins(hhmm: String): Int? {
            val parts = hhmm.split(":")
            if (parts.size != 2) return null
            val h = parts[0].toIntOrNull() ?: return null
            val m = parts[1].toIntOrNull() ?: return null
            return h * 60 + m
        }

        fun renderWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            isUpdating: Boolean
        ) {
            val prefs = context.getSharedPreferences(WidgetNetworkHelper.PREFS_NAME, Context.MODE_PRIVATE)
            val group = prefs.getString("group", "АТ-26") ?: "АТ-26"
            val dayKey = prefs.getString("day_$appWidgetId", "auto") ?: "auto"
            val teacherPayload = buildTeacherWidgetPayload(context, group, dayKey)
            val appDataStr = prefs.getString("cached_app_data_$group", null)
            val localFromAppData = if (teacherPayload == null && appDataStr != null) {
                WidgetNetworkHelper.buildWidgetPayloadFromAppData(appDataStr, group, dayKey)
            } else null
            val cached = teacherPayload?.toString()
                ?: localFromAppData?.toString()
                ?: prefs.getString("last_json_$group", null)
            val isOffline = if (teacherPayload != null) false else prefs.getBoolean("offline_$group", false)

            if (cached != null) {
                renderFromJson(context, appWidgetManager, appWidgetId, group, cached, isUpdating, isOffline)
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
            val effectiveDay = json.optString("dayKey", "today")
            views.setTextViewText(
                R.id.tv_day_toggle,
                if (effectiveDay == "tomorrow") "⇄ Сегодня" else "⇄ Завтра"
            )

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
            views.setOnClickPendingIntent(
                R.id.tv_day_toggle,
                makePendingIntent(context, ACTION_TOGGLE_DAY, appWidgetId, 5)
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
