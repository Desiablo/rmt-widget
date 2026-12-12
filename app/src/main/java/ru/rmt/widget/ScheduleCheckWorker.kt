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

class ScheduleCheckWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : Worker(appContext, workerParams) {

    override fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences(WidgetNetworkHelper.PREFS_NAME, Context.MODE_PRIVATE)
        val group = prefs.getString("group", "АТ-26") ?: "АТ-26"
        val isTeacher = prefs.getString("user_role", "student") == "teacher"

        val widgetBody = WidgetNetworkHelper.fetchWidgetJsonWithRetry(group)
        if (widgetBody != null) {
            prefs.edit()
                .putString("last_json_$group", widgetBody)
                .putBoolean("offline_$group", false)
                .apply()
        } else {
            prefs.edit()
                .putBoolean("offline_$group", true)
                .apply()
        }

        val freshJsonStr = WidgetNetworkHelper.fetchAppDataJsonWithRetry(group)
        if (freshJsonStr != null) {
            prefs.edit()
                .putString("cached_app_data_$group", freshJsonStr)
                .putBoolean("offline_$group", false)
                .apply()
        }

        RmtWidgetProvider.refreshAll(applicationContext)
        RmtMiniWidgetProvider.refreshAll(applicationContext)

        if (!prefs.getBoolean("bg_notify_enabled", true)) return Result.success()
        if (freshJsonStr == null) {
            return if (widgetBody != null) Result.success() else Result.retry()
        }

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

            val todayObj = freshObj.optJSONObject("today")
            val tomorrowObj = freshObj.optJSONObject("tomorrow")

            val newFingerprint = buildString {
                append(todayObj?.optString("dateStr")).append("|")
                append(todayObj?.optBoolean("hasReplacements")).append("|")
                append(todayObj?.optJSONArray("lessons")?.toString()).append("||")
                append(tomorrowObj?.optString("dateStr")).append("|")
                append(tomorrowObj?.optBoolean("hasReplacements")).append("|")
                append(tomorrowObj?.optJSONArray("lessons")?.toString())
            }

            val oldFingerprint = prefs.getString("bg_fingerprint_$group", null)
            prefs.edit()
                .putString("bg_fingerprint_$group", newFingerprint)
                .apply()

            if (oldFingerprint != null && oldFingerprint != newFingerprint) {
                val hasRepl = (todayObj?.optBoolean("hasReplacements") == true) ||
                    (tomorrowObj?.optBoolean("hasReplacements") == true)
                val title = if (hasRepl) {
                    "⚡ Замены в расписании ($group)"
                } else {
                    "📅 Обновилось расписание ($group)"
                }
                val text = "Появились изменения в парах или кабинетах. Нажми, чтобы открыть."
                sendNotification(title, text)
            }
        } catch (_: Exception) {
        }

        return Result.success()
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
            .setSmallIcon(R.drawable.ic_launcher_rmt)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        nm.notify(2026, notif)
    }
}
