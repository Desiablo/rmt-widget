package ru.rmt.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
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
        val isTeacher = prefs.getString("user_role", "student") == "teacher"

        val body = WidgetNetworkHelper.fetchWidgetJsonWithRetry(group)
        if (body != null) {
            prefs.edit()
                .putString("last_json_$group", body)
                .putBoolean("offline_$group", false)
                .apply()
        } else {
            prefs.edit()
                .putBoolean("offline_$group", true)
                .apply()
        }

        if (isTeacher) {
            val appDataStr = WidgetNetworkHelper.fetchAppDataJsonWithRetry(group)
            if (appDataStr != null) {
                prefs.edit()
                    .putString("cached_app_data_$group", appDataStr)
                    .putBoolean("offline_$group", false)
                    .apply()
            }
        }

        val manager = AppWidgetManager.getInstance(applicationContext)

        val largeIds = manager.getAppWidgetIds(ComponentName(applicationContext, RmtWidgetProvider::class.java))
        for (id in largeIds) {
            RmtWidgetProvider.renderWidget(applicationContext, manager, id, isUpdating = false)
        }

        val miniIds = manager.getAppWidgetIds(ComponentName(applicationContext, RmtMiniWidgetProvider::class.java))
        for (id in miniIds) {
            RmtMiniWidgetProvider.renderMiniWidget(applicationContext, manager, id, isUpdating = false)
        }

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
