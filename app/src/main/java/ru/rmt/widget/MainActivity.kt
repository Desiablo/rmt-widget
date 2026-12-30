package ru.rmt.widget

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {

    private val executor = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences(WidgetNetworkHelper.PREFS_NAME, Context.MODE_PRIVATE) }

    private var currentTab = 0
    private var selectedDayTab = 0
    private var selectedBellDay = 1
    private var appDataJson: JSONObject? = null
    private var teacherQuery = ""
    private var userManuallyPickedDay = false
    private lateinit var contentContainer: LinearLayout
    private lateinit var navButtons: List<TextView>
    private lateinit var profileBar: LinearLayout
    private lateinit var groupChipsRow: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor("#0B0D14")
        window.navigationBarColor = Color.parseColor("#121520")

        requestNotificationPermissionIfNeeded()
        scheduleBackgroundWorker()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B0D14"))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(10))
        }

        val logoIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_rmt_logo)
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(10)
            }
        }
        titleCol.addView(TextView(this).apply {
            text = "РМТ Расписание"
            setTextColor(Color.WHITE)
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
        })
        titleCol.addView(TextView(this).apply {
            text = "Ижевск • v${BuildConfig.VERSION_NAME}"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 11f
        })

        val refreshTopBtn = TextView(this).apply {
            text = "↻ Обновить"
            setTextColor(Color.parseColor("#FCA5A5"))
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(12), dp(7), dp(12), dp(7))
            background = makeRoundRect("#2A131C", 12, "#55D91E36")
            setOnClickListener {
                fetchAppData(forceToast = true)
                refreshAllWidgets()
            }
        }

        topBar.addView(logoIcon)
        topBar.addView(titleCol)
        topBar.addView(refreshTopBtn)
        root.addView(topBar)

        profileBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(2), dp(18), dp(6))
        }
        root.addView(profileBar)

        val chipsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        groupChipsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(2), dp(18), dp(8))
        }
        chipsScroll.addView(groupChipsRow)
        root.addView(chipsScroll)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            isFillViewport = true
        }
        contentContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(4), dp(18), dp(24))
        }
        scroll.addView(contentContainer)
        root.addView(scroll)

        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#121520"))
            setPadding(dp(4), dp(8), dp(4), dp(10))
        }

        val tabTitles = listOf("📅 Пары", "📝 Экзамены", "🔔 Звонки", "👨‍🏫 Преподы", "🛠 Учёба", "⚙️ Виджет")
        navButtons = tabTitles.mapIndexed { idx, label ->
            TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = 10.5f
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(2), dp(8), dp(2), dp(8))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    currentTab = idx
                    updateNavHighlight()
                    renderCurrentTab()
                }
            }
        }
        navButtons.forEach { bottomBar.addView(it) }
        root.addView(bottomBar)

        setContentView(root)

        val currentGroup = getActiveGroup()
        val cachedStr = prefs.getString("cached_app_data_$currentGroup", null)
        if (cachedStr != null) {
            try {
                appDataJson = JSONObject(cachedStr)
                maybeAutoSelectTomorrow()
            } catch (_: Exception) {
            }
        }

        rebuildProfileBar()
        rebuildGroupChips()
        updateNavHighlight()
        renderCurrentTab()
        fetchAppData(forceToast = false)
        val hasIncomingLink = handleIncomingLinkIntent(intent)
        val savedToken = prefs.getString("session_token", null)
        if (!hasIncomingLink) {
            if (savedToken.isNullOrBlank()) {
                showBotLinkDialog(mandatory = true)
            } else {
                syncProfileFromServer(savedToken)
            }
        }
    }

    private var mandatoryLinkDialog: android.app.AlertDialog? = null

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingLinkIntent(intent)
    }

    private fun handleIncomingLinkIntent(incoming: Intent?): Boolean {
        val uri = incoming?.data ?: return false
        if (uri.scheme == "rmtwidget" && uri.host == "link") {
            val code = uri.getQueryParameter("code")?.filter { it.isDigit() }.orEmpty()
            if (code.length == 6) {
                incoming.data = null
                linkWithBotCode(code)
                return true
            }
        }
        return false
    }

    private fun showBotLinkDialog(mandatory: Boolean = false) {
        if (mandatory && mandatoryLinkDialog?.isShowing == true) return
        val input = EditText(this).apply {
            hint = "6-значный код из бота"
            inputType = InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        val builder = android.app.AlertDialog.Builder(this)
            .setTitle(if (mandatory) "🔐 Вход через Telegram-бота" else "Привязка к Telegram-боту")
            .setMessage("В боте нажми «📱 Приложение» → «🔗 Привязать Android-приложение» и введи 6-значный код (или перейди по кнопке из бота):")
            .setView(input)
            .setCancelable(!mandatory)
            .setPositiveButton("Привязать", null)

        if (!mandatory) {
            builder.setNegativeButton("Закрыть", null)
            builder.setNeutralButton("Отвязать") { _, _ ->
                prefs.edit()
                    .remove("session_token")
                    .putBoolean("linked_from_bot", false)
                    .putBoolean("role_is_teacher", false)
                    .putBoolean("is_main_admin", false)
                    .putBoolean("is_beta_tester", false)
                    .apply()
                rebuildProfileBar()
                showBotLinkDialog(mandatory = true)
            }
        }

        val dialog = builder.create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val code = input.text.toString().filter { it.isDigit() }
                if (code.length != 6) {
                    Toast.makeText(this, "Нужно ровно 6 цифр", Toast.LENGTH_SHORT).show()
                } else {
                    linkWithBotCode(code)
                }
            }
        }
        if (mandatory) {
            mandatoryLinkDialog = dialog
        }
        dialog.show()
    }

    private fun applySyncedProfile(profile: JSONObject, newSessionToken: String? = null) {
        val newGroup = profile.optString("group", "").trim().ifEmpty { "АТ-26" }
        val isTeacher = profile.optBoolean("is_teacher", false)
        val teacherName = profile.optString("teacher_name", "").trim()
        val fullName = profile.optString("full_name", "").trim()

        val editor = prefs.edit()
            .putString("group", newGroup)
            .putString("user_role", if (isTeacher) "teacher" else "student")
            .putBoolean("role_is_teacher", isTeacher)
            .putBoolean("linked_from_bot", true)
            .putBoolean("is_main_admin", profile.optBoolean("is_main_admin", false))
            .putBoolean("is_beta_tester", profile.optBoolean("is_beta_tester", false))
        if (!newSessionToken.isNullOrBlank()) {
            editor.putString("session_token", newSessionToken)
        }
        if (teacherName.isNotEmpty()) {
            editor.putString("selected_teacher", teacherName)
        }
        if (fullName.isNotEmpty()) {
            editor.putString("user_full_name", fullName)
        }
        editor.apply()
    }

    private fun syncProfileFromServer(token: String) {
        executor.execute {
            val profile = WidgetNetworkHelper.syncProfileByToken(token) ?: return@execute
            runOnUiThread {
                applySyncedProfile(profile)
                rebuildProfileBar()
                rebuildGroupChips()
                renderCurrentTab()
                fetchAppData(forceToast = false)
                refreshAllWidgets()
            }
        }
    }

    private fun linkWithBotCode(code: String) {
        Toast.makeText(this, "Привязываю к боту...", Toast.LENGTH_SHORT).show()
        executor.execute {
            val profile = WidgetNetworkHelper.linkProfileByCode(code)
            runOnUiThread {
                if (profile == null) {
                    Toast.makeText(this, "Код недействителен или истёк", Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                val token = profile.optString("sessionToken", "").trim()
                applySyncedProfile(profile, token)
                mandatoryLinkDialog?.dismiss()
                mandatoryLinkDialog = null

                rebuildProfileBar()
                rebuildGroupChips()
                renderCurrentTab()
                fetchAppData(forceToast = false)
                refreshAllWidgets()

                val isTeacher = profile.optBoolean("is_teacher", false)
                val teacherName = profile.optString("teacher_name", "").trim()
                val newGroup = profile.optString("group", "").trim().ifEmpty { "АТ-26" }
                val msg = if (isTeacher && teacherName.isNotEmpty()) {
                    "✅ Привязано! Преподаватель: $teacherName"
                } else {
                    "✅ Привязано! Группа: $newGroup"
                }
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun refreshAllWidgets() {
        RmtWidgetProvider.refreshAll(this)
        RmtMiniWidgetProvider.refreshAll(this)
        RmtStripWidgetProvider.renderAll(this, isUpdating = false)
        RmtTeacherWidgetProvider.renderAll(this, isUpdating = false)
        RmtTeacherStripWidgetProvider.renderAll(this, isUpdating = false)
    }

    private fun isTeacherMode(): Boolean {
        return prefs.getString("user_role", "student") == "teacher"
    }

    private fun setTeacherMode(enabled: Boolean) {
        prefs.edit().putString("user_role", if (enabled) "teacher" else "student").apply()
        if (enabled && getSelectedTeacher() == null) {
            val first = RmtStaticData.TEACHERS.firstOrNull()
            if (first != null) {
                prefs.edit().putString("selected_teacher", first.fullName).apply()
            }
        }
        rebuildProfileBar()
        rebuildGroupChips()
        renderCurrentTab()
        RmtWidgetProvider.refreshAll(this)
        RmtMiniWidgetProvider.refreshAll(this)
    }

    private fun getSelectedTeacher(): TeacherInfo? {
        val savedName = prefs.getString("selected_teacher", null)
        return RmtStaticData.findTeacherByNameOrSurname(savedName)
    }

    private fun setSelectedTeacher(teacher: TeacherInfo) {
        prefs.edit()
            .putString("user_role", "teacher")
            .putString("selected_teacher", teacher.fullName)
            .apply()
        rebuildProfileBar()
        rebuildGroupChips()
        renderCurrentTab()
        RmtWidgetProvider.refreshAll(this)
        RmtMiniWidgetProvider.refreshAll(this)
    }

    private fun showTeacherPickerDialog() {
        val names = RmtStaticData.TEACHERS.map { "${it.shortName} • ${it.role}" }.toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle("Выбери преподавателя")
            .setItems(names) { _, which ->
                setSelectedTeacher(RmtStaticData.TEACHERS[which])
            }
            .show()
    }

    private fun rebuildProfileBar() {
        profileBar.removeAllViews()
        val teacherMode = isTeacherMode()

        val studentChip = TextView(this).apply {
            text = "🎓 Студент"
            textSize = 11.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(if (!teacherMode) Color.WHITE else Color.parseColor("#94A3B8"))
            setPadding(dp(11), dp(5), dp(11), dp(5))
            background = if (!teacherMode) makeRoundRect("#D91E36", 10) else makeRoundRect("#151822", 10, "#262B3D")
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8) }
            setOnClickListener {
                if (teacherMode) setTeacherMode(false)
            }
        }

        val teacherChip = TextView(this).apply {
            val activeTeacher = getSelectedTeacher()
            val label = if (teacherMode && activeTeacher != null) {
                "👨‍🏫 ${activeTeacher.shortName}"
            } else {
                "👨‍🏫 Преподаватель"
            }
            text = label
            textSize = 11.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(if (teacherMode) Color.WHITE else Color.parseColor("#94A3B8"))
            setPadding(dp(11), dp(5), dp(11), dp(5))
            background = if (teacherMode) makeRoundRect("#2563EB", 10) else makeRoundRect("#151822", 10, "#262B3D")
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener {
                if (!teacherMode) {
                    setTeacherMode(true)
                }
                showTeacherPickerDialog()
            }
        }

        profileBar.addView(studentChip)
        val allowTeacherSwitch = prefs.getBoolean("role_is_teacher", false) || prefs.getBoolean("is_main_admin", false)
        if (allowTeacherSwitch) {
            profileBar.addView(teacherChip)
        }

        val linked = prefs.getBoolean("linked_from_bot", false)
        val linkChip = TextView(this).apply {
            text = if (linked) "🔗 Бот ✓" else "🔗 Бот"
            textSize = 11.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(if (linked) Color.parseColor("#86EFAC") else Color.parseColor("#CBD5E1"))
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = if (linked) makeRoundRect("#14281E", 10, "#3386EFAC") else makeRoundRect("#151822", 10, "#262B3D")
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(8) }
            setOnClickListener { showBotLinkDialog() }
        }
        profileBar.addView(linkChip)
    }

    private fun maybeAutoSelectTomorrow() {
        if (userManuallyPickedDay) return
        val todayObj = appDataJson?.optJSONObject("today") ?: return
        val tomorrowObj = appDataJson?.optJSONObject("tomorrow") ?: return
        if (tomorrowObj.optBoolean("notFound", false) || tomorrowObj.optBoolean("isSunday", false)) return

        val lessons = todayObj.optJSONArray("lessons") ?: return
        if (lessons.length() == 0) return

        val lastLesson = lessons.getJSONObject(lessons.length() - 1)
        val lastEnd = parseTimeMinutes(lastLesson.optString("timeEnd", "")) ?: return
        val nowMin = getCurrentMinutesOfDay()
        if (nowMin >= lastEnd) {
            selectedDayTab = 1
        }
    }

    private fun getActiveGroup(): String {
        return prefs.getString("group", "АТ-26") ?: "АТ-26"
    }

    private fun setActiveGroup(group: String) {
        prefs.edit().putString("group", group).apply()
        val savedSet = getSavedGroups().toMutableList()
        if (!savedSet.contains(group)) {
            savedSet.add(0, group)
            if (savedSet.size > 6) savedSet.removeLast()
            prefs.edit().putString("saved_groups", savedSet.joinToString(",")).apply()
        }
        val cachedStr = prefs.getString("cached_app_data_$group", null)
        appDataJson = if (cachedStr != null) {
            try { JSONObject(cachedStr) } catch (_: Exception) { null }
        } else null

        rebuildGroupChips()
        renderCurrentTab()
        fetchAppData(forceToast = false)
        RmtWidgetProvider.refreshAll(this)
        RmtMiniWidgetProvider.refreshAll(this)
    }

    private fun removeSavedGroup(groupToRemove: String) {
        val currentList = getSavedGroups().toMutableList()
        if (currentList.size <= 1) {
            Toast.makeText(this, "Нельзя удалить единственную группу", Toast.LENGTH_SHORT).show()
            return
        }
        currentList.remove(groupToRemove)
        prefs.edit()
            .putString("saved_groups", currentList.joinToString(","))
            .remove("cached_app_data_$groupToRemove")
            .remove("last_json_$groupToRemove")
            .remove("bg_fingerprint_$groupToRemove")
            .apply()

        if (getActiveGroup() == groupToRemove) {
            setActiveGroup(currentList.first())
        } else {
            rebuildGroupChips()
        }
        Toast.makeText(this, "Группа $groupToRemove удалена", Toast.LENGTH_SHORT).show()
    }

    private fun getSavedGroups(): List<String> {
        val raw = prefs.getString("saved_groups", "АТ-26") ?: "АТ-26"
        return raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    private fun getAvailableGroups(): List<String> {
        val remoteArr = appDataJson?.optJSONArray("groups")
        if (remoteArr != null && remoteArr.length() > 0) {
            val list = mutableListOf<String>()
            for (i in 0 until remoteArr.length()) {
                val g = remoteArr.optString(i, "").trim()
                if (g.isNotEmpty()) list.add(g)
            }
            if (list.isNotEmpty()) return list
        }
        val allGroupsToday = appDataJson?.optJSONObject("allGroupsToday")
        if (allGroupsToday != null && allGroupsToday.length() > 0) {
            val keys = mutableListOf<String>()
            val it = allGroupsToday.keys()
            while (it.hasNext()) keys.add(it.next())
            if (keys.isNotEmpty()) return keys.sorted()
        }
        return RmtStaticData.ALL_GROUPS
    }

    private fun rebuildGroupChips() {
        groupChipsRow.removeAllViews()
        val active = getActiveGroup()
        val saved = getSavedGroups()

        for (grp in saved) {
            val isSelected = grp == active
            val chip = TextView(this).apply {
                text = grp
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(if (isSelected) Color.WHITE else Color.parseColor("#94A3B8"))
                setPadding(dp(12), dp(5), dp(12), dp(5))
                background = if (isSelected) makeRoundRect("#D91E36", 10) else makeRoundRect("#181B26", 10, "#2A3042")
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(8) }
                setOnClickListener {
                    if (grp != active) setActiveGroup(grp)
                }
                setOnLongClickListener {
                    confirmRemoveGroupDialog(grp)
                    true
                }
            }
            groupChipsRow.addView(chip)
        }

        val addBtn = TextView(this).apply {
            text = "+ Группа"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = makeRoundRect("#151822", 10, "#2A3042")
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = if (saved.size > 1) dp(8) else 0 }
            setOnClickListener { showGroupPickerDialog() }
        }
        groupChipsRow.addView(addBtn)

        if (saved.size > 1) {
            val manageBtn = TextView(this).apply {
                text = "✕"
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#94A3B8"))
                setPadding(dp(9), dp(5), dp(9), dp(5))
                background = makeRoundRect("#151822", 10, "#2A3042")
                setOnClickListener { showManageSavedGroupsDialog() }
            }
            groupChipsRow.addView(manageBtn)
        }
    }

    private fun confirmRemoveGroupDialog(group: String) {
        if (getSavedGroups().size <= 1) {
            Toast.makeText(this, "Нельзя удалить единственную сохранённую группу", Toast.LENGTH_SHORT).show()
            return
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("Удалить группу $group?")
            .setMessage("Группа исчезнет из панели быстрого доступа, а её кэш очистится.")
            .setPositiveButton("Удалить") { _, _ -> removeSavedGroup(group) }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun showManageSavedGroupsDialog() {
        val saved = getSavedGroups()
        if (saved.size <= 1) return
        val items = saved.map { "🗑 Удалить $it" }.toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle("Управление сохранёнными группами")
            .setItems(items) { _, which ->
                removeSavedGroup(saved[which])
            }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun showGroupPickerDialog() {
        val groupsArray = getAvailableGroups().toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle("Выбери учебную группу РМТ")
            .setItems(groupsArray) { _, which ->
                setActiveGroup(groupsArray[which])
            }
            .show()
    }

    private fun updateNavHighlight() {
        navButtons.forEachIndexed { idx, tv ->
            if (idx == currentTab) {
                tv.setTextColor(Color.WHITE)
                tv.background = makeRoundRect("#241318", 12, "#55D91E36")
            } else {
                tv.setTextColor(Color.parseColor("#64748B"))
                tv.background = null
            }
        }
    }

    private fun fetchAppData(forceToast: Boolean) {
        val targetGroup = getActiveGroup()
        executor.execute {
            val jsonStr = WidgetNetworkHelper.fetchAppDataJsonWithRetry(targetGroup)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (jsonStr != null) {
                    prefs.edit().putString("cached_app_data_$targetGroup", jsonStr).apply()
                    if (targetGroup == getActiveGroup()) {
                        try {
                            appDataJson = JSONObject(jsonStr)
                            maybeAutoSelectTomorrow()
                            if (currentTab == 0 || currentTab == 1 || currentTab == 3) renderCurrentTab()
                            RmtWidgetProvider.refreshAll(this)
                            RmtMiniWidgetProvider.refreshAll(this)
                            if (forceToast) Toast.makeText(this, "Расписание обновлено", Toast.LENGTH_SHORT).show()
                        } catch (_: Exception) {
                        }
                    }
                } else if (forceToast && targetGroup == getActiveGroup()) {
                    Toast.makeText(this, "Сервер пока спит или нет сети", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun shouldBypassFeatureGuards(): Boolean {
        if (prefs.getBoolean("is_main_admin", false)) return true
        val betaOn = appDataJson?.optBoolean("betaMode", false) == true
        return betaOn && prefs.getBoolean("is_beta_tester", false)
    }

    private fun isFeatureEnabledInApp(featureKey: String): Boolean {
        val featuresObj = appDataJson?.optJSONObject("features") ?: return true
        return featuresObj.optBoolean(featureKey, true)
    }

    private fun renderDisabledStubCard(title: String, message: String) {
        val card = makeCard("#231419", "#66D91E36")
        card.addView(TextView(this).apply {
            text = title
            setTextColor(Color.parseColor("#FCA5A5"))
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
        })
        card.addView(TextView(this).apply {
            text = message
            setTextColor(Color.parseColor("#E2E8F0"))
            textSize = 13f
            setPadding(0, dp(8), 0, 0)
        })
        contentContainer.addView(card)
    }

    private fun renderCurrentTab() {
        contentContainer.removeAllViews()
        val isMainAdmin = prefs.getBoolean("is_main_admin", false)
        val maintenanceOn = appDataJson?.optBoolean("maintenanceMode", false) == true
        val disabledMsg = appDataJson?.optString("featureDisabledMsg", "")
            ?.takeIf { it.isNotBlank() }
            ?: "⛔️ Функция временно отключена администратором."

        if (currentTab != 5 && maintenanceOn && !isMainAdmin) {
            renderDisabledStubCard(
                "🛠 Технические работы",
                "Бот и приложение временно на техническом обслуживании. Скоро всё вернётся в штатный режим!"
            )
            return
        }

        if (!shouldBypassFeatureGuards()) {
            val featureKey = when (currentTab) {
                0 -> "schedule"
                2 -> "bells"
                3 -> "handbook"
                else -> null
            }
            if (featureKey != null && !isFeatureEnabledInApp(featureKey)) {
                renderDisabledStubCard("⛔️ Раздел отключён", disabledMsg)
                return
            }
        }

        when (currentTab) {
            0 -> renderScheduleTab()
            1 -> renderExamsTab()
            2 -> renderBellsTab()
            3 -> renderTeachersTab()
            4 -> renderToolsTab()
            5 -> renderSettingsTab()
        }
    }

    private fun renderScheduleTab() {
        val group = getActiveGroup()
        val teacherMode = isTeacherMode()
        val activeTeacher = getSelectedTeacher()

        val countdownCard = makeCard("#1A1320", "#44D91E36")
        val (cdTitle, cdSub) = computeSemesterCountdown()
        countdownCard.addView(TextView(this).apply {
            text = cdTitle
            setTextColor(Color.parseColor("#FCA5A5"))
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
        })
        countdownCard.addView(TextView(this).apply {
            text = cdSub
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 11.5f
            setPadding(0, dp(2), 0, 0)
        })
        contentContainer.addView(countdownCard)

        val dayToggleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12); bottomMargin = dp(12) }
        }

        val todayBtn = TextView(this).apply {
            text = "Сегодня"
            gravity = Gravity.CENTER
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(10), 0, dp(10))
            setTextColor(if (selectedDayTab == 0) Color.WHITE else Color.parseColor("#94A3B8"))
            background = if (selectedDayTab == 0) makeRoundRect("#D91E36", 12) else makeRoundRect("#151822", 12, "#262B3D")
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
            setOnClickListener {
                userManuallyPickedDay = true
                selectedDayTab = 0
                renderCurrentTab()
            }
        }

        val tomorrowBtn = TextView(this).apply {
            text = "Завтра"
            gravity = Gravity.CENTER
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(10), 0, dp(10))
            setTextColor(if (selectedDayTab == 1) Color.WHITE else Color.parseColor("#94A3B8"))
            background = if (selectedDayTab == 1) makeRoundRect("#D91E36", 12) else makeRoundRect("#151822", 12, "#262B3D")
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                userManuallyPickedDay = true
                selectedDayTab = 1
                renderCurrentTab()
            }
        }

        dayToggleRow.addView(todayBtn)
        dayToggleRow.addView(tomorrowBtn)
        contentContainer.addView(dayToggleRow)

        val dayKey = if (selectedDayTab == 0) "today" else "tomorrow"

        if (teacherMode && activeTeacher != null) {
            renderTeacherScheduleForDay(activeTeacher, group, dayKey)
            return
        }

        val dayObj = appDataJson?.optJSONObject(dayKey)
        if (dayObj == null) {
            val loadingCard = makeCard()
            loadingCard.addView(TextView(this).apply {
                text = "Загружаю расписание группы $group с сервера..."
                setTextColor(Color.WHITE)
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
            })
            loadingCard.addView(TextView(this).apply {
                text = "Если сервер на Render заснул, пробуждение займёт 15–25 секунд."
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 12f
                setPadding(0, dp(4), 0, 0)
            })
            contentContainer.addView(loadingCard)
            return
        }

        val dateStr = dayObj.optString("dateStr", "")
        val hasRepl = dayObj.optBoolean("hasReplacements", false)
        val isShort = dayObj.optBoolean("isShortened", false)
        val isSunday = dayObj.optBoolean("isSunday", false)
        val notFound = dayObj.optBoolean("notFound", false)

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        headerRow.addView(TextView(this).apply {
            text = "$group • $dateStr"
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })

        if (hasRepl) {
            headerRow.addView(TextView(this).apply {
                text = "⚡ ЗАМЕНЫ"
                setTextColor(Color.parseColor("#FCA5A5"))
                textSize = 10.5f
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(8), dp(3), dp(8), dp(3))
                background = makeRoundRect("#38D91E36", 8)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(6) }
            })
        } else if (isShort) {
            headerRow.addView(TextView(this).apply {
                text = "⏱ СОКР."
                setTextColor(Color.parseColor("#FDE047"))
                textSize = 10.5f
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(8), dp(3), dp(8), dp(3))
                background = makeRoundRect("#33EAB308", 8)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(6) }
            })
        }

        val lessons = dayObj.optJSONArray("lessons") ?: JSONArray()
        if (!isSunday && !notFound && lessons.length() > 0) {
            headerRow.addView(TextView(this).apply {
                text = "📋"
                textSize = 12f
                setPadding(dp(8), dp(3), dp(8), dp(3))
                background = makeRoundRect("#1A1F2E", 8, "#2D3548")
                setOnClickListener { copyScheduleToClipboard(group, dateStr, lessons) }
            })
        }
        contentContainer.addView(headerRow)

        if (isSunday) {
            val emptyCard = makeCard()
            emptyCard.addView(TextView(this).apply {
                text = "🎉 Воскресенье — выходной день"
                setTextColor(Color.WHITE)
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
            })
            contentContainer.addView(emptyCard)
            return
        }

        if (notFound) {
            val emptyCard = makeCard()
            emptyCard.addView(TextView(this).apply {
                text = "📭 Расписание на $dateStr ещё не выложили на сайт РМТ"
                setTextColor(Color.WHITE)
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
            })
            contentContainer.addView(emptyCard)
            return
        }

        if (lessons.length() == 0) {
            val emptyCard = makeCard()
            emptyCard.addView(TextView(this).apply {
                text = "✨ На этот день пар нет — отдыхай"
                setTextColor(Color.WHITE)
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
            })
            contentContainer.addView(emptyCard)
            return
        }

        renderLessonCards(lessons, isToday = selectedDayTab == 0)
    }

    private fun renderTeacherScheduleForDay(teacher: TeacherInfo, fallbackGroup: String, dayKey: String) {
        val dayObj = appDataJson?.optJSONObject(dayKey)
        val dateLabel = dayObj?.optString("dateStr")?.takeIf { it.isNotEmpty() }
            ?: if (dayKey == "today") "Сегодня" else "Завтра"

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        headerRow.addView(TextView(this).apply {
            text = "👨‍🏫 ${teacher.shortName} • $dateLabel"
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        headerRow.addView(TextView(this).apply {
            text = "Сменить"
            setTextColor(Color.parseColor("#93C5FD"))
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = makeRoundRect("#172554", 8, "#2563EB")
            setOnClickListener { showTeacherPickerDialog() }
        })
        contentContainer.addView(headerRow)

        val found = RmtStaticData.collectTeacherLessonsForDay(appDataJson, teacher.surname, dayKey)
        if (found.isEmpty()) {
            val emptyCard = makeCard()
            emptyCard.addView(TextView(this).apply {
                val hasAllGroups = appDataJson?.optJSONObject("allGroupsToday") != null ||
                    appDataJson?.optJSONObject("allGroupsTomorrow") != null
                text = if (hasAllGroups) {
                    "✨ По фамилии ${teacher.surname} пар на этот день не найдено"
                } else {
                    "⏳ Нет данных по всем группам ($fallbackGroup) для сборки пар преподавателя"
                }
                setTextColor(Color.WHITE)
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
            })
            emptyCard.addView(TextView(this).apply {
                text = "Нажми «↻ Обновить», чтобы подтянуть свежие данные с сервера."
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 12f
                setPadding(0, dp(4), 0, 0)
            })
            contentContainer.addView(emptyCard)
            return
        }

        val arr = JSONArray()
        found.forEach { arr.put(it) }
        renderLessonCards(arr, isToday = dayKey == "today")
    }

    private fun renderLessonCards(lessons: JSONArray, isToday: Boolean) {
        val nowMin = getCurrentMinutesOfDay()
        var totalMins = 0

        for (i in 0 until lessons.length()) {
            val item = lessons.getJSONObject(i)
            val num = item.optInt("num", 0)
            val title = item.optString("title", "")
            val timeStart = item.optString("timeStart", "")
            val timeEnd = item.optString("timeEnd", "")
            val cab = item.optString("cab", "")
            val isRepl = item.optBoolean("isRepl", false)

            val startM = parseTimeMinutes(timeStart)
            val endM = parseTimeMinutes(timeEnd)
            if (startM != null && endM != null && endM > startM) {
                totalMins += (endM - startM)
            }

            val isNow = isToday && startM != null && endM != null && nowMin in startM until endM
            val isDone = isToday && endM != null && nowMin >= endM

            val cardBg = when {
                isNow -> "#26131C"
                isRepl -> "#1E1624"
                else -> "#151822"
            }
            val borderCol = when {
                isNow -> "#D91E36"
                isRepl -> "#7E22CE"
                else -> "#232838"
            }

            val lessonCard = makeCard(cardBg, borderCol).apply {
                alpha = if (isDone) 0.55f else 1.0f
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
            }

            val topLine = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val numLabel = if (num == 0) "УТРО" else "$num ПАРА"
            val timeRange = if (timeStart.isNotEmpty() && timeEnd.isNotEmpty()) "$timeStart – $timeEnd" else ""

            topLine.addView(TextView(this).apply {
                text = if (isNow) "🔴 ИДЁТ СЕЙЧАС • $numLabel ($timeRange)" else "$numLabel • $timeRange"
                setTextColor(if (isNow) Color.parseColor("#FCA5A5") else Color.parseColor("#94A3B8"))
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })

            if (isRepl) {
                topLine.addView(TextView(this).apply {
                    text = "ЗАМЕНА"
                    setTextColor(Color.parseColor("#E9D5FF"))
                    textSize = 9.5f
                    setTypeface(null, Typeface.BOLD)
                    setPadding(dp(6), dp(2), dp(6), dp(2))
                    background = makeRoundRect("#581C87", 6)
                })
            }

            lessonCard.addView(topLine)

            lessonCard.addView(TextView(this).apply {
                text = title
                setTextColor(Color.WHITE)
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setPadding(0, dp(4), 0, dp(6))
            })

            val bottomMeta = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            if (cab.isNotEmpty()) {
                bottomMeta.addView(TextView(this).apply {
                    text = cab
                    setTextColor(Color.parseColor("#FCA5A5"))
                    textSize = 11f
                    setTypeface(null, Typeface.BOLD)
                    setPadding(dp(8), dp(2), dp(8), dp(2))
                    background = makeRoundRect("#33D91E36", 8)
                })
            }

            if (isNow && endM != null) {
                val left = endM - nowMin
                bottomMeta.addView(TextView(this).apply {
                    text = "  • Осталось $left мин."
                    setTextColor(Color.parseColor("#86EFAC"))
                    textSize = 11.5f
                    setTypeface(null, Typeface.BOLD)
                })
            }

            lessonCard.addView(bottomMeta)
            contentContainer.addView(lessonCard)
        }

        val hours = totalMins / 60
        val mins = totalMins % 60
        contentContainer.addView(TextView(this).apply {
            text = "Всего пар: ${lessons.length()} • В техникуме: ~${hours} ч ${mins} мин"
            setTextColor(Color.parseColor("#64748B"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(8))
        })
    }

    private fun renderExamsTab() {
        val group = getActiveGroup()
        val exams = RmtStaticData.parseExamsFromAppData(appDataJson, group)

        contentContainer.addView(TextView(this).apply {
            text = "Экзамены и консультации • $group"
            setTextColor(Color.WHITE)
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, dp(10))
        })

        if (exams.isEmpty()) {
            val card = makeCard("#161924", "#2E3548")
            card.addView(TextView(this).apply {
                text = "📝 Расписание сессии и консультаций пока не опубликовано"
                setTextColor(Color.WHITE)
                textSize = 14.5f
                setTypeface(null, Typeface.BOLD)
            })
            card.addView(TextView(this).apply {
                text = "Когда на сайте РМТ или в API появится массив exams для группы $group, даты, время, аудитории и консультации автоматически появятся здесь."
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 12.5f
                setPadding(0, dp(6), 0, 0)
            })
            contentContainer.addView(card)
            return
        }

        for (ex in exams) {
            val card = makeCard("#151822", "#2B3144").apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
            }
            card.addView(TextView(this).apply {
                text = ex.kind.uppercase(Locale.getDefault())
                setTextColor(Color.parseColor("#FCA5A5"))
                textSize = 10.5f
                setTypeface(null, Typeface.BOLD)
            })
            card.addView(TextView(this).apply {
                text = ex.subject
                setTextColor(Color.WHITE)
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setPadding(0, dp(3), 0, dp(4))
            })
            val metaParts = listOfNotNull(
                ex.dateStr.takeIf { it.isNotEmpty() },
                ex.timeStr.takeIf { it.isNotEmpty() },
                ex.cab.takeIf { it.isNotEmpty() }?.let { "каб. $it" }
            )
            if (metaParts.isNotEmpty()) {
                card.addView(TextView(this).apply {
                    text = metaParts.joinToString(" • ")
                    setTextColor(Color.parseColor("#CBD5E1"))
                    textSize = 12f
                })
            }
            contentContainer.addView(card)
        }
    }

    private fun copyScheduleToClipboard(group: String, dateStr: String, lessons: JSONArray) {
        val text = buildString {
            appendLine("📅 Расписание РМТ • $group ($dateStr)")
            for (i in 0 until lessons.length()) {
                val item = lessons.getJSONObject(i)
                val num = item.optInt("num", 0)
                val title = item.optString("title", "")
                val ts = item.optString("timeStart", "")
                val te = item.optString("timeEnd", "")
                val cab = item.optString("cab", "")
                val prefix = if (num == 0) "• Утро" else "$num."
                val timePart = if (ts.isNotEmpty() && te.isNotEmpty()) " ($ts–$te)" else ""
                val cabPart = if (cab.isNotEmpty()) " — $cab" else ""
                appendLine("$prefix $title$timePart$cabPart")
            }
        }.trim()

        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Расписание РМТ", text))
        Toast.makeText(this, "Расписание скопировано в буфер", Toast.LENGTH_SHORT).show()
    }

    private fun renderBellsTab() {
        contentContainer.addView(TextView(this).apply {
            text = "Расписание звонков РМТ"
            setTextColor(Color.WHITE)
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, dp(10))
        })

        val daySwitchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }

        val labels = listOf("Понедельник", "Вт – Пт", "Суббота")
        labels.forEachIndexed { idx, lbl ->
            val btn = TextView(this).apply {
                text = lbl
                gravity = Gravity.CENTER
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setPadding(0, dp(9), 0, dp(9))
                setTextColor(if (selectedBellDay == idx) Color.WHITE else Color.parseColor("#94A3B8"))
                background = if (selectedBellDay == idx) makeRoundRect("#D91E36", 10) else makeRoundRect("#151822", 10, "#262B3D")
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < 2) marginEnd = dp(6)
                }
                setOnClickListener { selectedBellDay = idx; renderCurrentTab() }
            }
            daySwitchRow.addView(btn)
        }
        contentContainer.addView(daySwitchRow)

        val list = when (selectedBellDay) {
            0 -> RmtStaticData.BELLS_MON
            2 -> RmtStaticData.BELLS_SAT
            else -> RmtStaticData.BELLS_TUE_FRI
        }

        for ((title, time, note) in list) {
            val card = makeCard().apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(TextView(this).apply {
                text = title
                setTextColor(Color.WHITE)
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(TextView(this).apply {
                text = time
                setTextColor(Color.parseColor("#FCA5A5"))
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(10), dp(4), dp(10), dp(4))
                background = makeRoundRect("#33D91E36", 8)
            })
            card.addView(row)
            card.addView(TextView(this).apply {
                text = note
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 12f
                setPadding(0, dp(4), 0, 0)
            })
            contentContainer.addView(card)
        }

        val lunchCard = makeCard("#161924", "#2E3548").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        lunchCard.addView(TextView(this).apply {
            text = "🍽 Потоки питания в столовой (на 2-й паре)"
            setTextColor(Color.WHITE)
            textSize = 13.5f
            setTypeface(null, Typeface.BOLD)
        })
        lunchCard.addView(TextView(this).apply {
            text = "• 1 поток (10:40 – 11:00): СЛ-26-1/2, М-26-1/2, РМ-26, РА-26-1/2, АТ-26, Э-26\n" +
                "• 2 поток (11:00 – 11:20): СЛ-25-1/2, М-25-1/2, РМ-25, РА-25, АТ-25, Э-25\n" +
                "• 3 поток (12:05 – 12:25): СЛ-24-1/2, РА-24, АТ-24-1/2"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 12f
            setPadding(0, dp(6), 0, 0)
        })
        contentContainer.addView(lunchCard)
    }

    private fun renderTeachersTab() {
        contentContainer.addView(TextView(this).apply {
            text = "Преподаватели и мастера РМТ"
            setTextColor(Color.WHITE)
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, dp(8))
        })

        val searchInput = EditText(this).apply {
            hint = "Поиск по фамилии или предмету..."
            setHintTextColor(Color.parseColor("#64748B"))
            setTextColor(Color.WHITE)
            textSize = 14f
            setText(teacherQuery)
            setSelection(teacherQuery.length)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = makeRoundRect("#151822", 14, "#2B3144")
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        contentContainer.addView(searchInput)

        val listHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        contentContainer.addView(listHolder)

        fun populateTeachers(q: String) {
            listHolder.removeAllViews()
            val norm = q.trim().lowercase()
            val allGroupsToday = appDataJson?.optJSONObject("allGroupsToday")

            val filtered = RmtStaticData.TEACHERS.filter { t ->
                norm.isEmpty() ||
                    t.fullName.lowercase().contains(norm) ||
                    t.subjects.lowercase().contains(norm) ||
                    t.role.lowercase().contains(norm)
            }

            for (t in filtered) {
                val surname = t.surname.lowercase()
                val liveMatches = mutableListOf<String>()

                if (allGroupsToday != null && surname.length >= 4) {
                    val keys = allGroupsToday.keys()
                    while (keys.hasNext()) {
                        val grpName = keys.next()
                        val arr = allGroupsToday.optJSONArray(grpName) ?: continue
                        for (i in 0 until arr.length()) {
                            val lesson = arr.getJSONObject(i)
                            val raw = lesson.optString("raw", "").lowercase()
                            if (raw.contains(surname)) {
                                val num = lesson.optInt("num", 0)
                                val cab = lesson.optString("cab", "")
                                liveMatches.add("$num пара • $grpName ${if (cab.isNotEmpty()) "($cab)" else ""}")
                            }
                        }
                    }
                }

                val card = makeCard().apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(8) }
                }
                card.addView(TextView(this).apply {
                    text = t.fullName
                    setTextColor(Color.WHITE)
                    textSize = 14.5f
                    setTypeface(null, Typeface.BOLD)
                })
                card.addView(TextView(this).apply {
                    text = "${t.role} • ${t.subjects}"
                    setTextColor(Color.parseColor("#94A3B8"))
                    textSize = 12f
                    setPadding(0, dp(2), 0, 0)
                })

                if (liveMatches.isNotEmpty()) {
                    card.addView(TextView(this).apply {
                        text = "📍 Сегодня ведёт: " + liveMatches.joinToString(", ")
                        setTextColor(Color.parseColor("#86EFAC"))
                        textSize = 11.5f
                        setTypeface(null, Typeface.BOLD)
                        setPadding(0, dp(6), 0, 0)
                    })
                }
                listHolder.addView(card)
            }
        }

        populateTeachers(teacherQuery)
        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                teacherQuery = s?.toString() ?: ""
                populateTeachers(teacherQuery)
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun renderToolsTab() {
        val absCard = makeCard().apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        val excHours = prefs.getInt("abs_excused", 0)
        val unexcHours = prefs.getInt("abs_unexcused", 0)

        absCard.addView(TextView(this).apply {
            text = "📊 Счётчик пропусков (Н-ок)"
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
        })
        absCard.addView(TextView(this).apply {
            text = "Уважительные (справка): $excHours ч  •  Неуважительные: $unexcHours ч\nВсего пропущено: ${excHours + unexcHours} ч"
            setTextColor(if (unexcHours >= 20) Color.parseColor("#FCA5A5") else Color.parseColor("#CBD5E1"))
            textSize = 12.5f
            setPadding(0, dp(4), 0, dp(8))
        })

        val absRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnAddExc = TextView(this).apply {
            text = "+2ч Справка"
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#86EFAC"))
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = makeRoundRect("#143326", 10)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
            setOnClickListener {
                prefs.edit().putInt("abs_excused", excHours + 2).apply()
                renderCurrentTab()
            }
        }
        val btnAddUnexc = TextView(this).apply {
            text = "+2ч Прогул"
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#FCA5A5"))
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = makeRoundRect("#38151E", 10)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
            setOnClickListener {
                prefs.edit().putInt("abs_unexcused", unexcHours + 2).apply()
                renderCurrentTab()
            }
        }
        val btnResetAbs = TextView(this).apply {
            text = "Сброс"
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = makeRoundRect("#1E2332", 10)
            setOnClickListener {
                prefs.edit().putInt("abs_excused", 0).putInt("abs_unexcused", 0).apply()
                renderCurrentTab()
            }
        }
        absRow.addView(btnAddExc)
        absRow.addView(btnAddUnexc)
        absRow.addView(btnResetAbs)
        absCard.addView(absRow)
        contentContainer.addView(absCard)

        val gpaCard = makeCard()
        gpaCard.addView(TextView(this).apply {
            text = "🎓 Калькулятор среднего балла"
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
        })
        val savedGrades = prefs.getString("saved_grades", "") ?: ""
        val etGrades = EditText(this).apply {
            hint = "Введи оценки подряд (например: 5453455)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#64748B"))
            textSize = 14f
            setText(savedGrades)
            setSelection(savedGrades.length)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = makeRoundRect("#0F1118", 10, "#2A3042")
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) }
        }
        val tvGpaResult = TextView(this).apply {
            setTextColor(Color.parseColor("#86EFAC"))
            textSize = 13.5f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(8), 0, 0)
        }

        fun updateGpaText(raw: String) {
            val digits = raw.mapNotNull { ch ->
                val v = ch.digitToIntOrNull()
                if (v != null && v in 2..5) v else null
            }
            if (digits.isEmpty()) {
                tvGpaResult.text = "Средний балл: —"
            } else {
                val avg = digits.average()
                val formatted = String.format(Locale.US, "%.2f", avg)
                val need5 = if (avg < 4.5) {
                    var count5 = 0
                    val sum = digits.sum()
                    val n = digits.size
                    while ((sum + 5.0 * count5) / (n + count5) < 4.5 && count5 < 50) count5++
                    " • До 4.5 (пятёрка): нужно $count5 пят."
                } else " • Идёт на пятёрку (≥ 4.5)!"
                tvGpaResult.text = "Средний балл: $formatted (${digits.size} оц.)$need5"
            }
        }

        updateGpaText(savedGrades)

        etGrades.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val str = s?.toString() ?: ""
                prefs.edit().putString("saved_grades", str).apply()
                updateGpaText(str)
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        gpaCard.addView(etGrades)
        gpaCard.addView(tvGpaResult)
        contentContainer.addView(gpaCard)
    }

    private fun renderSettingsTab() {
        val themeCard = makeCard().apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        themeCard.addView(TextView(this).apply {
            text = "🎨 Стиль виджетов на рабочем столе"
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
        })
        themeCard.addView(TextView(this).apply {
            text = "Применяется сразу ко всем виджетам (4×2 и 2×1)."
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 12f
            setPadding(0, dp(2), 0, dp(10))
        })

        val currentTheme = prefs.getString("widget_theme", "rmt_dark") ?: "rmt_dark"
        val themes = listOf(
            Triple("rmt_dark", "Фирменный РМТ (тёмно-бордовый)", "Классический градиент техникума"),
            Triple("liquid_glass", "Жидкое стекло", "Глянцевый перелив и световой контур поверх обоев"),
            Triple("glass", "Полупрозрачное стекло", "Эффект матового стекла поверх обоев"),
            Triple("material_you", "Material You (Динамический)", "Подстраивается под палитру обоев Android 12+"),
            Triple("system", "Системный (День / Ночь)", "Светлый днём, тёмный ночью"),
            Triple("amoled", "Минимализм AMOLED", "Глубокий чёрный фон без лишних акцентов"),
            Triple("clear", "Кристально прозрачный", "Почти невидимая подложка поверх обоев")
        )

        for ((key, title, desc) in themes) {
            val selected = key == currentTheme
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = if (selected) makeRoundRect("#2A131C", 12, "#D91E36") else makeRoundRect("#0F1118", 12, "#242938")
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
                setOnClickListener {
                    prefs.edit().putString("widget_theme", key).apply()
                    RmtWidgetProvider.refreshAll(this@MainActivity)
                    RmtMiniWidgetProvider.refreshAll(this@MainActivity)
                    renderCurrentTab()
                }
            }
            row.addView(TextView(this).apply {
                text = (if (selected) "✅ " else "○ ") + title
                setTextColor(Color.WHITE)
                textSize = 13.5f
                setTypeface(null, Typeface.BOLD)
            })
            row.addView(TextView(this).apply {
                text = desc
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 11.5f
            })
            themeCard.addView(row)
        }
        contentContainer.addView(themeCard)

        val pinCard = makeCard().apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        pinCard.addView(TextView(this).apply {
            text = "📌 Добавить виджеты на экран"
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, dp(8))
        })

        val pinRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnPinLarge = TextView(this).apply {
            text = "+ Виджет 4×2"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = makeRoundRect("#D91E36", 12)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
            setOnClickListener { requestPinWidget(RmtWidgetProvider::class.java) }
        }
        val btnPinMini = TextView(this).apply {
            text = "+ Мини 2×1"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = makeRoundRect("#2563EB", 12)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { requestPinWidget(RmtMiniWidgetProvider::class.java) }
        }
        pinRow.addView(btnPinLarge)
        pinRow.addView(btnPinMini)
        pinCard.addView(pinRow)
        contentContainer.addView(pinCard)

        val notifCard = makeCard().apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        val notifRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val notifCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        notifCol.addView(TextView(this).apply {
            text = "🔔 Пуш-уведомления о заменах"
            setTextColor(Color.WHITE)
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
        })
        notifCol.addView(TextView(this).apply {
            text = "Фоновая проверка каждые 30 минут без открытия приложения"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 11.5f
        })
        val swNotif = SwitchCompat(this).apply {
            isChecked = prefs.getBoolean("bg_notify_enabled", true)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean("bg_notify_enabled", checked).apply()
                if (checked) scheduleBackgroundWorker()
            }
        }
        notifRow.addView(notifCol)
        notifRow.addView(swNotif)
        notifCard.addView(notifRow)
        contentContainer.addView(notifCard)

        val updCard = makeCard()
        updCard.addView(TextView(this).apply {
            text = "🚀 Обновление приложения"
            setTextColor(Color.WHITE)
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
        })
        updCard.addView(TextView(this).apply {
            text = "Текущая версия: ${BuildConfig.VERSION_NAME}"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 12f
            setPadding(0, dp(2), 0, dp(8))
        })
        val btnCheckUpd = TextView(this).apply {
            text = "Проверить новую версию на GitHub"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = makeRoundRect("#1E2433", 12, "#334155")
            setOnClickListener { checkGitHubUpdate() }
        }
        updCard.addView(btnCheckUpd)
        contentContainer.addView(updCard)
    }

    private fun checkGitHubUpdate() {
        Toast.makeText(this, "Проверяю релизы на GitHub...", Toast.LENGTH_SHORT).show()
        executor.execute {
            try {
                val currentVersionName = BuildConfig.VERSION_NAME
                val currentVersionCode = BuildConfig.VERSION_CODE
                val latestRelease = fetchLatestGitHubRelease()

                if (latestRelease == null) {
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            Toast.makeText(this, "Не удалось проверить обновления", Toast.LENGTH_SHORT).show()
                        }
                    }
                    return@execute
                }

                val (latestTag, downloadPageUrl) = latestRelease
                val isNewer = isRemoteVersionNewer(latestTag, currentVersionName)

                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (isNewer) {
                        android.app.AlertDialog.Builder(this)
                            .setTitle("Доступно обновление $latestTag")
                            .setMessage("Вышла новая версия приложения РМТ (установлена $currentVersionName). Открыть страницу скачивания APK?")
                            .setPositiveButton("Скачать") { _, _ ->
                                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(downloadPageUrl)))
                            }
                            .setNegativeButton("Позже", null)
                            .show()
                    } else {
                        Toast.makeText(
                            this,
                            "У тебя актуальная версия ($currentVersionName, сборка $currentVersionCode)",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            } catch (_: Exception) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        Toast.makeText(this, "Не удалось проверить обновления", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun fetchLatestGitHubRelease(): Pair<String, String>? {
        try {
            val latestUrl = URL("https://github.com/Desiablo/rmt-widget/releases/latest")
            val conn = (latestUrl.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("User-Agent", "RMT-Widget-Android")
            }
            val code = conn.responseCode
            val location = conn.getHeaderField("Location") ?: ""
            conn.disconnect()

            if (code in 300..399 && location.contains("/releases/tag/")) {
                val tag = Uri.decode(location.substringAfterLast("/releases/tag/").substringBefore("?").trim())
                if (tag.isNotEmpty() && !tag.equals("latest", ignoreCase = true)) {
                    val fullUrl = if (location.startsWith("http")) location else "https://github.com$location"
                    return tag to fullUrl
                }
            }
        } catch (_: Exception) {
        }

        val apiUrl = URL("https://api.github.com/repos/Desiablo/rmt-widget/releases")
        val conn = (apiUrl.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "RMT-Widget-Android")
        }
        try {
            if (conn.responseCode != 200) return null
            val arr = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
            for (i in 0 until arr.length()) {
                val rel = arr.optJSONObject(i) ?: continue
                if (rel.optBoolean("draft", false)) continue
                val tag = rel.optString("tag_name", "").trim()
                if (tag.isEmpty() || tag.equals("latest", ignoreCase = true)) continue
                val htmlUrl = rel.optString("html_url", "https://github.com/Desiablo/rmt-widget/releases")
                return tag to htmlUrl
            }
        } finally {
            conn.disconnect()
        }
        return null
    }

    private fun normalizeVersionParts(raw: String): Pair<List<Int>, String> {
        val cleaned = raw.lowercase(Locale.US)
            .removePrefix("v")
            .trim()
            .replace(Regex("\\s+"), "-")
        val numericPart = cleaned.substringBefore("-")
        val suffix = cleaned.substringAfter("-", "")
        val nums = numericPart.split(".").map { it.toIntOrNull() ?: 0 }
        return nums to suffix
    }

    private fun isRemoteVersionNewer(remoteRaw: String, localRaw: String): Boolean {
        val (remoteNums, remoteSuffix) = normalizeVersionParts(remoteRaw)
        val (localNums, localSuffix) = normalizeVersionParts(localRaw)
        val maxLen = maxOf(remoteNums.size, localNums.size)

        for (i in 0 until maxLen) {
            val r = remoteNums.getOrElse(i) { 0 }
            val l = localNums.getOrElse(i) { 0 }
            if (r != l) return r > l
        }

        if (remoteSuffix == localSuffix) return false
        if (remoteSuffix.isEmpty() && localSuffix.isNotEmpty()) return true
        return false
    }

    private fun requestPinWidget(providerClass: Class<*>) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val appWidgetManager = AppWidgetManager.getInstance(this)
            val myProvider = ComponentName(this, providerClass)
            if (appWidgetManager.isRequestPinAppWidgetSupported) {
                appWidgetManager.requestPinAppWidget(myProvider, null, null)
            } else {
                Toast.makeText(this, "Удерживай пустое место на рабочем столе -> Виджеты -> РМТ", Toast.LENGTH_LONG).show()
            }
        } else {
            Toast.makeText(this, "Добавь виджет через меню рабочего стола", Toast.LENGTH_LONG).show()
        }
    }

    private fun scheduleBackgroundWorker() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val req = PeriodicWorkRequestBuilder<ScheduleCheckWorker>(30, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "rmt_schedule_bg_check",
            ExistingPeriodicWorkPolicy.KEEP,
            req
        )
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
            }
        }
    }

    private fun computeSemesterCountdown(): Pair<String, String> {
        val now = Calendar.getInstance()
        val year = now.get(Calendar.YEAR)
        val month = now.get(Calendar.MONTH)
        val day = now.get(Calendar.DAY_OF_MONTH)

        if ((month == Calendar.DECEMBER && day >= 31) || (month == Calendar.JANUARY && day <= 13)) {
            val endHolidays = Calendar.getInstance().apply {
                val targetYear = if (month == Calendar.DECEMBER) year + 1 else year
                set(targetYear, Calendar.JANUARY, 14, 0, 0, 0)
            }
            val diffMs = endHolidays.timeInMillis - now.timeInMillis
            val daysLeft = (diffMs / (1000L * 60 * 60 * 24)).coerceAtLeast(0)
            return "🎄 Зимние каникулы! До учёбы: $daysLeft дн." to "Отдых с 31 декабря по 13 января • РМТ Ижевск"
        }

        val target = Calendar.getInstance()
        val eventName: String
        val subText: String
        if (month in Calendar.SEPTEMBER..Calendar.DECEMBER) {
            target.set(year, Calendar.DECEMBER, 31, 0, 0, 0)
            eventName = "до зимних каникул"
            subText = "1-й семестр (каникулы с 31 декабря) • РМТ Ижевск"
        } else if (month in Calendar.JANUARY..Calendar.MAY) {
            target.set(year, Calendar.JUNE, 27, 0, 0, 0)
            eventName = "до летних каникул и конца курса"
            subText = "2-й семестр / учебный график РМТ Ижевск"
        } else {
            target.set(year, Calendar.SEPTEMBER, 1, 0, 0, 0)
            eventName = "до начала нового учебного года"
            subText = "Летние каникулы • РМТ Ижевск"
        }

        val diffMs = target.timeInMillis - now.timeInMillis
        val days = (diffMs / (1000L * 60 * 60 * 24)).coerceAtLeast(0)
        return "⏳ Осталось $days дн. $eventName" to subText
    }

    private fun getCurrentMinutesOfDay(): Int {
        val cal = Calendar.getInstance()
        return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    }

    private fun parseTimeMinutes(hhmm: String): Int? {
        val parts = hhmm.split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        return h * 60 + m
    }

    private fun makeCard(fillHex: String = "#151822", strokeHex: String = "#232838"): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = makeRoundRect(fillHex, 16, strokeHex)
        }
    }

    private fun makeRoundRect(fillHex: String, radiusDp: Int, strokeHex: String? = null): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(Color.parseColor(fillHex))
            if (strokeHex != null) {
                setStroke(dp(1), Color.parseColor(strokeHex))
            }
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }
}
