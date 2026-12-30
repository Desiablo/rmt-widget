package ru.rmt.widget

import android.content.Context
import android.content.res.Configuration
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Calendar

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

    fun fetchTeacherScheduleJsonWithRetry(teacher: String): String? {
        val encoded = URLEncoder.encode(teacher, "UTF-8")
        return fetchUrlWithRetry("$BASE_URL/api/teacher-schedule?teacher=$encoded")
    }

    fun linkProfileByCode(code: String): JSONObject? {
        val clean = code.filter { it.isDigit() }
        if (clean.length != 6) return null
        val body = fetchUrlWithRetry("$BASE_URL/api/link-profile?code=$clean") ?: return null
        return try {
            val obj = JSONObject(body)
            if (obj.optBoolean("ok", false)) obj else null
        } catch (_: Exception) {
            null
        }
    }

    fun syncProfileByToken(token: String): JSONObject? {
        val clean = token.trim()
        if (clean.length < 16) return null
        val encoded = URLEncoder.encode(clean, "UTF-8")
        val body = fetchUrlWithRetry("$BASE_URL/api/profile-sync?token=$encoded") ?: return null
        return try {
            val obj = JSONObject(body)
            if (obj.optBoolean("ok", false)) obj else null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Строит JSON-пейлоад для преподавательских виджетов напрямую из /api/teacher-schedule.
     */
    fun buildTeacherWidgetPayloadFromSchedule(
        teacherJsonStr: String,
        teacherLabel: String,
        dayKey: String = "auto"
    ): JSONObject? {
        return try {
            val root = JSONObject(teacherJsonStr)
            val cal = Calendar.getInstance()
            val curMinutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            val isSundayNow = cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY

            val resolvedKey = when (dayKey) {
                "today" -> "today"
                "tomorrow" -> "tomorrow"
                else -> if (isSundayNow || curMinutes >= 17 * 60 + 30) "tomorrow" else "today"
            }

            var dayObj = root.optJSONObject(resolvedKey)
            var effectiveKey = resolvedKey
            if (dayKey == "auto" && dayObj?.optBoolean("isSunday") == true) {
                dayObj = root.optJSONObject("tomorrow")
                effectiveKey = "tomorrow"
            }

            val dayWord = if (effectiveKey == "today") "Сегодня" else "Завтра"
            val dateStr = dayObj?.optString("dateStr", "") ?: ""
            val shortName = teacherLabel.ifEmpty { root.optString("teacher", "Преподаватель") }
            val dayLabel = buildString {
                append(dayWord)
                if (dateStr.isNotEmpty()) append(" (").append(dateStr).append(")")
            }

            val lessonsArr = dayObj?.optJSONArray("lessons") ?: JSONArray()
            val lessons = mutableListOf<JSONObject>()
            for (i in 0 until lessonsArr.length()) {
                val item = lessonsArr.optJSONObject(i) ?: continue
                lessons.add(item)
            }

            if (dayObj == null || dayObj.optBoolean("notFound", false) || dayObj.optBoolean("isSunday", false) || lessons.isEmpty()) {
                return JSONObject()
                    .put("group", shortName)
                    .put("dayKey", effectiveKey)
                    .put("statusLabel", if (dayObj?.optBoolean("isSunday") == true) "ВЫХОДНОЙ" else dayWord.uppercase())
                    .put("mainSubject", if (dayObj?.optBoolean("notFound") == true) "Нет расписания" else "Пар нет")
                    .put("mainCab", "Преподаватель")
                    .put("mainTime", "— : —")
                    .put("dayLabel", dayLabel)
                    .put("dots", "")
                    .put("nextList", JSONArray())
            }

            var activeIdx = 0
            var allEndedToday = false
            var statusLabel = if (effectiveKey == "today") "СЛЕДУЮЩАЯ ПАРА" else "ЗАВТРА"

            if (effectiveKey == "today") {
                val idx = lessons.indexOfFirst { item ->
                    val endMin = parseMinutes(item.optString("timeEnd", item.optString("end", "")))
                    endMin == null || curMinutes < endMin
                }
                if (idx == -1) {
                    allEndedToday = true
                    activeIdx = lessons.lastIndex
                    statusLabel = "ПАРЫ ЗАКОНЧИЛИСЬ"
                } else {
                    activeIdx = idx
                    val active = lessons[activeIdx]
                    val startMin = parseMinutes(active.optString("timeStart", active.optString("start", "")))
                    val endMin = parseMinutes(active.optString("timeEnd", active.optString("end", "")))
                    val num = active.optInt("num", 0)
                    statusLabel = when {
                        startMin != null && endMin != null && curMinutes in startMin until endMin ->
                            if (num > 0) "ИДЁТ $num ПАРА" else "ИДЁТ СЕЙЧАС"
                        num > 0 -> "$num ПАРА"
                        else -> "СЛЕДУЮЩАЯ ПАРА"
                    }
                }
            }

            val active = lessons[activeIdx]
            val activeGrp = active.optString("group", "")
            val activeRaw = active.optString("subject", active.optString("title", active.optString("raw", "Пара")))
            val activeTitle = if (activeGrp.isNotEmpty() && !activeRaw.startsWith(activeGrp)) "$activeGrp • $activeRaw" else activeRaw
            val activeCab = active.optString("cab", active.optString("room", "")).ifEmpty { "РМТ" }
            val activeStart = active.optString("timeStart", active.optString("start", ""))
            val activeEnd = active.optString("timeEnd", active.optString("end", ""))
            val activeTime = if (activeStart.isNotEmpty() && activeEnd.isNotEmpty()) {
                "$activeStart – $activeEnd"
            } else {
                active.optString("bell", activeStart).ifEmpty { "— : —" }
            }

            val nextList = JSONArray()
            if (!allEndedToday) {
                for (i in (activeIdx + 1) until lessons.size) {
                    val item = lessons[i]
                    val grp = item.optString("group", "")
                    val subj = item.optString("subject", item.optString("title", item.optString("raw", "")))
                    val title = if (grp.isNotEmpty() && !subj.startsWith(grp)) "$grp • $subj" else subj
                    val num = item.optInt("num", 0)
                    val ts = item.optString("timeStart", item.optString("start", ""))
                    val te = item.optString("timeEnd", item.optString("end", ""))
                    val cab = item.optString("cab", item.optString("room", ""))
                    val sub = buildList {
                        if (num > 0) add("$num пара")
                        if (ts.isNotEmpty() && te.isNotEmpty()) add("$ts–$te")
                        if (cab.isNotEmpty()) add(cab)
                    }.joinToString(" • ")
                    nextList.put(JSONObject().put("title", title).put("sub", sub))
                }
            }

            JSONObject()
                .put("group", shortName)
                .put("dayKey", effectiveKey)
                .put("statusLabel", statusLabel)
                .put("mainSubject", activeTitle)
                .put("mainCab", activeCab)
                .put("mainTime", activeTime)
                .put("dayLabel", dayLabel)
                .put("dots", "")
                .put("nextList", nextList)
        } catch (_: Exception) {
            null
        }
    }

    fun parseMinutes(hhmm: String): Int? {
        val parts = hhmm.trim().split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        return h * 60 + m
    }

    /**
     * Строит JSON-пейлоад для виджета локально из ответа /api/app-data,
     * чтобы не делать второй сетевой запрос и мгновенно переключать «Сегодня / Завтра».
     */
    fun buildWidgetPayloadFromAppData(
        appDataStr: String,
        group: String,
        dayKey: String = "auto"
    ): JSONObject? {
        return try {
            val root = JSONObject(appDataStr)
            val cal = Calendar.getInstance()
            val curMinutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            val isSundayNow = cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY

            val resolvedKey = when (dayKey) {
                "today" -> "today"
                "tomorrow" -> "tomorrow"
                else -> if (isSundayNow || curMinutes >= 17 * 60 + 30) "tomorrow" else "today"
            }

            var dayObj = root.optJSONObject(resolvedKey)
            var effectiveKey = resolvedKey
            if (dayKey == "auto" && dayObj?.optBoolean("isSunday") == true) {
                dayObj = root.optJSONObject("tomorrow")
                effectiveKey = "tomorrow"
            }

            val dayWord = if (effectiveKey == "today") "Сегодня" else "Завтра"
            val dateStr = dayObj?.optString("dateStr", "") ?: ""
            val hasRepl = dayObj?.optBoolean("hasReplacements", false) == true
            val isShortened = dayObj?.optBoolean("isShortened", false) == true
            val dayLabelBase = buildString {
                append(dayWord)
                if (dateStr.isNotEmpty()) append(" (").append(dateStr).append(")")
                if (hasRepl) append(" 🔄")
                if (isShortened) append(" ⏱")
            }

            if (dayObj == null || dayObj.optBoolean("notFound", false)) {
                return JSONObject()
                    .put("group", group)
                    .put("dayKey", effectiveKey)
                    .put("statusLabel", dayWord.uppercase())
                    .put("mainSubject", "Расписание не выложено")
                    .put("mainCab", "Ждём на сайте РМТ")
                    .put("mainTime", "— : —")
                    .put("dayLabel", dayLabelBase)
                    .put("dots", "")
                    .put("nextList", JSONArray())
            }

            if (dayObj.optBoolean("isSunday", false)) {
                return JSONObject()
                    .put("group", group)
                    .put("dayKey", effectiveKey)
                    .put("statusLabel", "ВЫХОДНОЙ")
                    .put("mainSubject", "Пар нет")
                    .put("mainCab", "Отдыхай")
                    .put("mainTime", "— : —")
                    .put("dayLabel", dayLabelBase)
                    .put("dots", "")
                    .put("nextList", JSONArray())
            }

            val lessonsArr = dayObj.optJSONArray("lessons") ?: JSONArray()
            val lessons = mutableListOf<JSONObject>()
            for (i in 0 until lessonsArr.length()) {
                val item = lessonsArr.optJSONObject(i) ?: continue
                lessons.add(item)
            }

            if (lessons.isEmpty()) {
                return JSONObject()
                    .put("group", group)
                    .put("dayKey", effectiveKey)
                    .put("statusLabel", if (effectiveKey == "today") "СЕГОДНЯ" else "ЗАВТРА")
                    .put("mainSubject", "Пар нет")
                    .put("mainCab", "Отдыхай")
                    .put("mainTime", "— : —")
                    .put("dayLabel", dayLabelBase)
                    .put("dots", "")
                    .put("nextList", JSONArray())
            }

            var activeIdx = 0
            var allEndedToday = false
            var statusLabel = if (effectiveKey == "today") "СЛЕДУЮЩАЯ ПАРА" else "ЗАВТРА"

            if (effectiveKey == "today") {
                val idx = lessons.indexOfFirst { item ->
                    val endMin = parseMinutes(item.optString("timeEnd", ""))
                    endMin == null || curMinutes < endMin
                }
                if (idx == -1) {
                    allEndedToday = true
                    activeIdx = lessons.lastIndex
                    statusLabel = "ПАРЫ ЗАКОНЧИЛИСЬ"
                } else {
                    activeIdx = idx
                    val active = lessons[activeIdx]
                    val startMin = parseMinutes(active.optString("timeStart", ""))
                    val endMin = parseMinutes(active.optString("timeEnd", ""))
                    val num = active.optInt("num", 0)
                    statusLabel = when {
                        startMin != null && endMin != null && curMinutes in startMin until endMin ->
                            if (num > 0) "ИДЁТ $num ПАРА" else "ИДЁТ СЕЙЧАС"
                        num > 0 -> "$num ПАРА"
                        else -> "СЛЕДУЮЩАЯ ПАРА"
                    }
                }
            }

            val active = lessons[activeIdx]
            val activeIsRepl = active.optBoolean("isRepl", false)
            val activeTitle = active.optString("title", "").ifEmpty { active.optString("raw", "Пара") }
            val activeCab = active.optString("cab", "").ifEmpty { "РМТ Ижевск" }
            val activeStart = active.optString("timeStart", "")
            val activeEnd = active.optString("timeEnd", "")
            val activeTime = if (activeStart.isNotEmpty() && activeEnd.isNotEmpty()) {
                "$activeStart – $activeEnd"
            } else {
                activeStart.ifEmpty { "— : —" }
            }

            val nextList = JSONArray()
            if (!allEndedToday) {
                for (i in (activeIdx + 1) until lessons.size) {
                    val item = lessons[i]
                    val num = item.optInt("num", 0)
                    val title = item.optString("title", "").ifEmpty { item.optString("raw", "") }
                    val replMark = if (item.optBoolean("isRepl", false)) " 🔄" else ""
                    val ts = item.optString("timeStart", "")
                    val te = item.optString("timeEnd", "")
                    val cab = item.optString("cab", "")
                    val sub = buildList {
                        if (num > 0) add("$num пара")
                        if (ts.isNotEmpty() && te.isNotEmpty()) add("$ts–$te")
                        if (cab.isNotEmpty()) add(cab)
                    }.joinToString(" • ")
                    nextList.put(
                        JSONObject()
                            .put("title", "$title$replMark")
                            .put("sub", sub)
                    )
                }
            }

            JSONObject()
                .put("group", group)
                .put("dayKey", effectiveKey)
                .put("statusLabel", statusLabel)
                .put("mainSubject", if (activeIsRepl) "$activeTitle 🔄" else activeTitle)
                .put("mainCab", activeCab)
                .put("mainTime", activeTime)
                .put("dayLabel", dayLabelBase)
                .put("dots", "")
                .put("nextList", nextList)
        } catch (_: Exception) {
            null
        }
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
