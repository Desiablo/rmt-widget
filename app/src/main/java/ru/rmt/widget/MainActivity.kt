package ru.rmt.widget

import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetManager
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
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {

    private val executor = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences(WidgetNetworkHelper.PREFS_NAME, Context.MODE_PRIVATE) }

    private var currentTab = 0
    private var selectedDayTab = 0 // 0 = Сегодня, 1 = Завтра
    private var selectedBellDay = 1 // 0 = Пн, 1 = Вт-Пт, 2 = Сб
    private var appDataJson: JSONObject? = null
    private var teacherQuery = ""
    private var lastScannedPdfUri: Uri? = null

    private lateinit var contentContainer: LinearLayout
    private lateinit var navButtons: List<TextView>
    private lateinit var groupChipsRow: LinearLayout

    private val scannerLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val pdf = scanResult?.pdf
            if (pdf != null) {
                lastScannedPdfUri = pdf.uri
                Toast.makeText(this, "PDF конспект готов (${pdf.pageCount} стр.)", Toast.LENGTH_LONG).show()
                if (currentTab == 3) renderCurrentTab()
            }
        }
    }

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

        // Top App Bar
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
            text = "Ижевск • v2.0"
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
                RmtWidgetProvider.refreshAll(this@MainActivity)
                RmtMiniWidgetProvider.refreshAll(this@MainActivity)
            }
        }

        topBar.addView(logoIcon)
        topBar.addView(titleCol)
        topBar.addView(refreshTopBtn)
        root.addView(topBar)

        // Quick Saved Groups Switcher Bar
        groupChipsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(2), dp(18), dp(8))
        }
        root.addView(groupChipsRow)

        // Main Scroll Container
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

        // Bottom Navigation Bar
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#121520"))
            setPadding(dp(6), dp(8), dp(6), dp(10))
        }

        val tabTitles = listOf("📅 Пары", "🔔 Звонки", "👨‍🏫 Преподы", "🛠 Учёба", "⚙️ Виджет")
        navButtons = tabTitles.mapIndexed { idx, label ->
            TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = 11.5f
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(4), dp(8), dp(4), dp(8))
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

        // Load cached app data immediately
        val currentGroup = getActiveGroup()
        val cachedStr = prefs.getString("cached_app_data_$currentGroup", null)
        if (cachedStr != null) {
            try {
                appDataJson = JSONObject(cachedStr)
            } catch (_: Exception) {
            }
        }

        rebuildGroupChips()
        updateNavHighlight()
        renderCurrentTab()
        fetchAppData(forceToast = false)
    }

    private fun getActiveGroup(): String {
        return prefs.getString("group", "АТ-26") ?: "АТ-26"
    }

    private fun setActiveGroup(group: String) {
        prefs.edit().putString("group", group).apply()
        val savedSet = getSavedGroups().toMutableList()
        if (!savedSet.contains(group)) {
            savedSet.add(0, group)
            if (savedSet.size > 4) savedSet.removeLast()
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

    private fun getSavedGroups(): List<String> {
        val raw = prefs.getString("saved_groups", "АТ-26") ?: "АТ-26"
        return raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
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
            setOnClickListener { showGroupPickerDialog() }
        }
        groupChipsRow.addView(addBtn)
    }

    private fun showGroupPickerDialog() {
        val groupsArray = RmtStaticData.ALL_GROUPS.toTypedArray()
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
        val group = getActiveGroup()
        executor.execute {
            val jsonStr = WidgetNetworkHelper.fetchAppDataJsonWithRetry(group)
            runOnUiThread {
                if (jsonStr != null) {
                    prefs.edit().putString("cached_app_data_$group", jsonStr).apply()
                    try {
                        appDataJson = JSONObject(jsonStr)
                        if (currentTab == 0 || currentTab == 2) renderCurrentTab()
                        if (forceToast) Toast.makeText(this, "Расписание обновлено", Toast.LENGTH_SHORT).show()
                    } catch (_: Exception) {
                    }
                } else if (forceToast) {
                    Toast.makeText(this, "Сервер пока спит или нет сети", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun renderCurrentTab() {
        contentContainer.removeAllViews()
        when (currentTab) {
            0 -> renderScheduleTab()
            1 -> renderBellsTab()
            2 -> renderTeachersTab()
            3 -> renderToolsTab()
            4 -> renderSettingsTab()
        }
    }

    // ==================== TAB 0: SCHEDULE ====================
    private fun renderScheduleTab() {
        val group = getActiveGroup()

        // Countdown banner (Session / Holidays)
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

        // Day Toggle (Сегодня / Завтра)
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
            setOnClickListener { selectedDayTab = 0; renderCurrentTab() }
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
            setOnClickListener { selectedDayTab = 1; renderCurrentTab() }
        }

        dayToggleRow.addView(todayBtn)
        dayToggleRow.addView(tomorrowBtn)
        contentContainer.addView(dayToggleRow)

        val dayKey = if (selectedDayTab == 0) "today" else "tomorrow"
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

        // Header info row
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
                text = "⚡ ЕСТЬ ЗАМЕНЫ"
                setTextColor(Color.parseColor("#FCA5A5"))
                textSize = 10.5f
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(8), dp(3), dp(8), dp(3))
                background = makeRoundRect("#38D91E36", 8)
            })
        } else if (isShort) {
            headerRow.addView(TextView(this).apply {
                text = "⏱ СОКРАЩЁННЫЙ"
                setTextColor(Color.parseColor("#FDE047"))
                textSize = 10.5f
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(8), dp(3), dp(8), dp(3))
                background = makeRoundRect("#33EAB308", 8)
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

        val lessons = dayObj.optJSONArray("lessons") ?: JSONArray()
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

            val isNow = (selectedDayTab == 0) && startM != null && endM != null && nowMin in startM until endM
            val isDone = (selectedDayTab == 0) && endM != null && nowMin >= endM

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

        // Day summary footer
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

    // ==================== TAB 1: BELLS ====================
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

        // Lunch waves card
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

    // ==================== TAB 2: TEACHERS SEARCH ====================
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
                val surname = t.fullName.split(" ").firstOrNull()?.lowercase() ?: ""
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

    // ==================== TAB 3: STUDENT TOOLS ====================
    private fun renderToolsTab() {
        val group = getActiveGroup()

        // 1. ML Kit Document Scanner (Конспекты в PDF)
        val scanCard = makeCard("#191524", "#4C1D95").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        scanCard.addView(TextView(this).apply {
            text = "📸 Сканер конспектов и документов в PDF"
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
        })
        scanCard.addView(TextView(this).apply {
            text = "Автоматически обрезает тетрадь, убирает тени, выравнивает свет и собирает многостраничный PDF."
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 12f
            setPadding(0, dp(4), 0, dp(10))
        })

        val scanBtnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val startScanBtn = TextView(this).apply {
            text = "📷 Сканировать конспект"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = makeRoundRect("#7C3AED", 12)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { launchMlKitScanner() }
        }
        scanBtnRow.addView(startScanBtn)

        if (lastScannedPdfUri != null) {
            val sharePdfBtn = TextView(this).apply {
                text = "📤 Поделиться PDF"
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = makeRoundRect("#2563EB", 12)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(8) }
                setOnClickListener {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/pdf"
                        putExtra(Intent.EXTRA_STREAM, lastScannedPdfUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(shareIntent, "Отправить конспект PDF"))
                }
            }
            scanBtnRow.addView(sharePdfBtn)
        }
        scanCard.addView(scanBtnRow)
        contentContainer.addView(scanCard)

        // 2. Absence Counter (Счётчик пропусков Н-ок)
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

        // 3. Starosta Raportichka Generator (Рапортичка для куратора)
        val rapCard = makeCard().apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        rapCard.addView(TextView(this).apply {
            text = "📋 Генератор рапортички старосты"
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
        })

        val etTotal = EditText(this).apply {
            hint = "Всего по списку (например, 25)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(prefs.getString("rap_total", "25"))
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#64748B"))
            textSize = 13f
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = makeRoundRect("#0F1118", 10, "#2A3042")
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) }
        }
        val etAbsent = EditText(this).apply {
            hint = "Отсутствуют (например: Иванов, Петров — болезнь)"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#64748B"))
            textSize = 13f
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = makeRoundRect("#0F1118", 10, "#2A3042")
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) }
        }
        val sendRapBtn = TextView(this).apply {
            text = "📤 Отправить рапортичку в Telegram / MAX"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = makeRoundRect("#D91E36", 12)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) }
            setOnClickListener {
                val totStr = etTotal.text.toString().ifBlank { "25" }
                prefs.edit().putString("rap_total", totStr).apply()
                val absStr = etAbsent.text.toString().trim()
                val dateFmt = SimpleDateFormat("dd.MM.yyyy", Locale("ru")).format(Date())
                val reportText = buildString {
                    appendLine("📋 Рапортичка группы $group за $dateFmt")
                    appendLine("По списку: $totStr чел.")
                    if (absStr.isEmpty()) {
                        appendLine("Присутствуют: $totStr чел. (все на месте)")
                    } else {
                        appendLine("Отсутствуют: $absStr")
                    }
                }
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, reportText)
                }
                startActivity(Intent.createChooser(share, "Отправить рапортичку"))
            }
        }
        rapCard.addView(etTotal)
        rapCard.addView(etAbsent)
        rapCard.addView(sendRapBtn)
        contentContainer.addView(rapCard)

        // 4. GPA Calculator (Калькулятор среднего балла)
        val gpaCard = makeCard()
        gpaCard.addView(TextView(this).apply {
            text = "🎓 Калькулятор среднего балла"
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
        })
        val etGrades = EditText(this).apply {
            hint = "Введи оценки подряд (например: 5453455)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#64748B"))
            textSize = 14f
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = makeRoundRect("#0F1118", 10, "#2A3042")
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) }
        }
        val tvGpaResult = TextView(this).apply {
            text = "Средний балл: —"
            setTextColor(Color.parseColor("#86EFAC"))
            textSize = 13.5f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(8), 0, 0)
        }
        etGrades.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val digits = (s?.toString() ?: "").mapNotNull { ch ->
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
                        var sum = digits.sum()
                        var n = digits.size
                        while ((sum + 5.0 * count5) / (n + count5) < 4.5 && count5 < 50) count5++
                        " • До «5» нужно пятёрок: $count5"
                    } else " • Идёт на пятёрку!"
                    tvGpaResult.text = "Средний балл: $formatted (${digits.size} оц.)$need5"
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        gpaCard.addView(etGrades)
        gpaCard.addView(tvGpaResult)
        contentContainer.addView(gpaCard)
    }

    // ==================== TAB 4: WIDGET SETTINGS & OTA ====================
    private fun renderSettingsTab() {
        // 1. Widget Theme Selector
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
            Triple("system", "Системный (День / Ночь)", "Светлый днём, тёмный ночью"),
            Triple("glass", "Полупрозрачное стекло", "Эффект матового стекла поверх обоев")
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

        // 2. Pin Widgets Directly to Home Screen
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

        // 3. Background Notifications Switch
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
        val swNotif = Switch(this).apply {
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

        // 4. GitHub Releases Update Checker
        val updCard = makeCard()
        updCard.addView(TextView(this).apply {
            text = "🚀 Обновление приложения"
            setTextColor(Color.WHITE)
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
        })
        updCard.addView(TextView(this).apply {
            text = "Текущая версия: 2.0 (сборка 4)"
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

    private fun launchMlKitScanner() {
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(20)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()

        val scanner = GmsDocumentScanning.getClient(options)
        scanner.getStartScanIntent(this)
            .addOnSuccessListener { intentSender ->
                scannerLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "Сканер недоступен: ${e.message}", Toast.LENGTH_LONG).show()
            }
    }

    private fun checkGitHubUpdate() {
        Toast.makeText(this, "Проверяю релизы на GitHub...", Toast.LENGTH_SHORT).show()
        executor.execute {
            try {
                val url = URL("https://api.github.com/repos/Desiablo/rmt-widget/releases/latest")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10000
                    readTimeout = 10000
                    setRequestProperty("Accept", "application/vnd.github+json")
                }
                if (conn.responseCode == 200) {
                    val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                    val tag = json.optString("tag_name", "")
                    val htmlUrl = json.optString("html_url", "https://github.com/Desiablo/rmt-widget/releases")
                    runOnUiThread {
                        if (tag.isNotEmpty() && tag != "v2.0") {
                            android.app.AlertDialog.Builder(this)
                                .setTitle("Доступно обновление $tag")
                                .setMessage("Вышла новая версия приложения РМТ. Открыть страницу скачивания APK?")
                                .setPositiveButton("Скачать") { _, _ ->
                                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(htmlUrl)))
                                }
                                .setNegativeButton("Позже", null)
                                .show()
                        } else {
                            Toast.makeText(this, "У тебя самая свежая версия!", Toast.LENGTH_SHORT).show()
                        }
                    }
                } else {
                    runOnUiThread {
                        Toast.makeText(this, "Новых релизов пока нет (v2.0 актуальна)", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (_: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Не удалось проверить обновления", Toast.LENGTH_SHORT).show()
                }
            }
        }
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
        val month = now.get(Calendar.MONTH) // 0-based
        val day = now.get(Calendar.DAY_OF_MONTH)

        // Зимние каникулы: 31 декабря - 13 января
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
}
