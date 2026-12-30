package ru.rmt.widget

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters

class WidgetUpdateWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : Worker(appContext, workerParams) {

    override fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences(WidgetNetworkHelper.PREFS_NAME, Context.MODE_PRIVATE)
        val group = prefs.getString("group", "АТ-26") ?: "АТ-26"

        // Один запрос вместо двух: получаем полный /api/app-data (сегодня + завтра)
        val appDataStr = WidgetNetworkHelper.fetchAppDataJsonWithRetry(group)
        if (appDataStr != null) {
            val builtWidget = WidgetNetworkHelper.buildWidgetPayloadFromAppData(appDataStr, group, "auto")
            val editor = prefs.edit()
                .putString("cached_app_data_$group", appDataStr)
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

        val selectedTeacher = prefs.getString("selected_teacher", null)?.trim().orEmpty()
        if (selectedTeacher.isNotEmpty()) {
            val teacherJsonStr = WidgetNetworkHelper.fetchTeacherScheduleJsonWithRetry(selectedTeacher)
            if (teacherJsonStr != null) {
                prefs.edit().putString("cached_teacher_$selectedTeacher", teacherJsonStr).apply()
            }
        }

        RmtWidgetProvider.renderAll(applicationContext, isUpdating = false)
        RmtMiniWidgetProvider.renderAll(applicationContext, isUpdating = false)
        RmtStripWidgetProvider.renderAll(applicationContext, isUpdating = false)
        RmtTeacherWidgetProvider.renderAll(applicationContext, isUpdating = false)
        RmtTeacherStripWidgetProvider.renderAll(applicationContext, isUpdating = false)

        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "rmt_widget_immediate_refresh"

        fun enqueueRefresh(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<WidgetUpdateWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
