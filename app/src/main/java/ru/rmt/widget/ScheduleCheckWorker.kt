package ru.rmt.widget

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONObject
import java.util.Calendar

class ScheduleCheckWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : Worker(appContext, workerParams) {

    override fun doWork(): Result {
        // Не дёргаем сеть глубокой ночью (23:00–05:59)
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (hour >= 23 || hour < 6) {
            return Result.success()
        }

        val prefs = applicationContext.getSharedPreferences(WidgetNetworkHelper.PREFS_NAME, Context.MODE_PRIVATE)
        val group = prefs.getString("group", "АТ-26") ?: "АТ-26"
        val isTeacher = prefs.getString("user_role", "student") == "teacher"

        // Один сетевой запрос вместо двух: /api/app-data содержит и сегодня, и завтра
        val freshJsonStr = WidgetNetworkHelper.fetchAppDataJsonWithRetry(group)
        if (freshJsonStr != null) {
            val builtWidget = WidgetNetworkHelper.buildWidgetPayloadFromAppData(freshJsonStr, group, "auto")
            val editor = prefs.edit()
                .putString("cached_app_data_$group", freshJsonStr)
                .putBoolean("offline_$group", false)
            if (builtWidget != null) {
                editor.putString("last_json_$group", builtWidget.toString())
            }
            editor.apply()
        } else {
            prefs.edit()
                .putBoolean("offline_$group", true)
                .apply()
        }

        // Если выбран преподаватель — обновляем его расписание напрямую через /api/teacher-schedule
        val selectedTeacher = prefs.getString("selected_teacher", null)?.trim().orEmpty()
        var teacherJsonStr: String? = null
        if (selectedTeacher.isNotEmpty()) {
            teacherJsonStr = WidgetNetworkHelper.fetchTeacherScheduleJsonWithRetry(selectedTeacher)
            if (teacherJsonStr != null) {
                prefs.edit().putString("cached_teacher_$selectedTeacher", teacherJsonStr).apply()
            }
        }

        // Перерисовываем все виджеты локально без запуска второго воркера
        RmtWidgetProvider.renderAll(applicationContext, isUpdating = false)
        RmtMiniWidgetProvider.renderAll(applicationContext, isUpdating = false)
        RmtStripWidgetProvider.renderAll(applicationContext, isUpdating = false)
        RmtTeacherWidgetProvider.renderAll(applicationContext, isUpdating = false)
        RmtTeacherStripWidgetProvider.renderAll(applicationContext, isUpdating = false)

        if (!prefs.getBoolean("bg_notify_enabled", true)) return Result.success()
        if (freshJsonStr == null) return Result.retry()

        try {
            val freshObj = JSONObject(freshJsonStr)

            if (isTeacher) {
                val teacher = RmtStaticData.findTeacherByNameOrSurname(prefs.getString("selected_teacher", null))
                    ?: RmtStaticData.TEACHERS.firstOrNull()
                if (teacher != null) {
                    val todayLessons = RmtStaticData.collectTeacherLessonsForDay(freshObj, teacher.surname, "today")
                    val tomorrowLessons = RmtStaticData.collectTeacherLessonsForDay(freshObj, teacher.surname, "tomorrow")
                    val teacherFp = buildString {
                        append(teacher.surname).append("|")
                        todayLessons.forEach { append(it.toString()).append(";") }
                        append("||")
                        tomorrowLessons.forEach { append(it.toString()).append(";") }
                    }
                    val oldTeacherFp = prefs.getString("bg_teacher_fp_${teacher.surname}", null)
                    prefs.edit().putString("bg_teacher_fp_${teacher.surname}", teacherFp).apply()

                    if (oldTeacherFp != null && oldTeacherFp != teacherFp) {
                        sendNotification(
                            "📅 Изменилось расписание (${teacher.shortName})",
                            "Обновились пары, группы или кабинеты. Нажми, чтобы открыть."
                        )
                    }
                    return Result.success()
                }
            }

            // Уведомляем ТОЛЬКО если у этой группы действительно есть замены (isRepl == true)
            val todayObj = freshObj.optJSONObject("today")
            val tomorrowObj = freshObj.optJSONObject("tomorrow")

            val todayRepls = collectReplacementsForDay(todayObj, "Сегодня")
            val tomorrowRepls = collectReplacementsForDay(tomorrowObj, "Завтра")
            val allRepls = todayRepls + tomorrowRepls

            val replFingerprint = buildString {
                append(todayObj?.optString("dateStr")).append(":")
                todayRepls.forEach { append(it).append(";") }
                append("||")
                append(tomorrowObj?.optString("dateStr")).append(":")
                tomorrowRepls.forEach { append(it).append(";") }
            }

            val oldFingerprint = prefs.getString("bg_repl_fp_$group", null)
            prefs.edit()
                .putString("bg_repl_fp_$group", replFingerprint)
                .apply()

            if (oldFingerprint != null && oldFingerprint != replFingerprint && allRepls.isNotEmpty()) {
                val preview = allRepls.take(2).joinToString(" • ")
                sendNotification(
                    "⚡ Замены в расписании ($group)",
                    preview
                )
            }
        } catch (_: Exception) {
        }

        return Result.success()
    }

    private fun collectReplacementsForDay(dayObj: JSONObject?, label: String): List<String> {
        if (dayObj == null || dayObj.optBoolean("notFound") || dayObj.optBoolean("isSunday")) {
            return emptyList()
        }
        val lessons = dayObj.optJSONArray("lessons") ?: return emptyList()
        val result = mutableListOf<String>()
        for (i in 0 until lessons.length()) {
            val item = lessons.optJSONObject(i) ?: continue
            if (!item.optBoolean("isRepl", false)) continue
            val num = item.optInt("num", 0)
            val title = item.optString("title", "").ifEmpty { item.optString("raw", "Замена") }
            val cab = item.optString("cab", "")
            val line = buildString {
                append(label)
                if (num > 0) append(" ").append(num).append(" п.: ") else append(": ")
                append(title)
                if (cab.isNotEmpty()) append(" (").append(cab).append(")")
            }
            result.add(line)
        }
        return result
    }

    private fun sendNotification(title: String, text: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val channelId = "rmt_schedule_updates"
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Обновления расписания и замены РМТ",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            nm.createNotificationChannel(channel)
        }

        val openIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            applicationContext,
            101,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        nm.notify(2026, notif)
    }
}
