package ru.rmt.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.*

class MainActivity : Activity() {

    private val allGroups = listOf(
        "М-26-1", "М-26-2", "СЛ-26-1", "СЛ-26-2", "РМ-26", "Э-26", "АТ-26", "РА-26-1", "РА-26-2",
        "М-25-1", "М-25-2", "СЛ-25-1", "СЛ-25-2", "РМ-25", "Э-25", "РА-25", "АТ-25",
        "СЛ-24-1", "СЛ-24-2", "РА-24", "АТ-24-1", "АТ-24-2"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("rmt_widget_prefs", Context.MODE_PRIVATE)
        val savedGroup = prefs.getString("group", "АТ-26") ?: "АТ-26"
        val savedUrl = prefs.getString("server_url", "https://rmt-schedule-bot.onrender.com") ?: ""

        val root = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0F1118"))
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 64, 48, 64)
        }

        val logoView = ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher_rmt)
            layoutParams = LinearLayout.LayoutParams(180, 180).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = 24
            }
        }

        val title = TextView(this).apply {
            text = "Виджет расписания РМТ"
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }

        val subtitle = TextView(this).apply {
            text = "Выбери свою группу и добавь виджет на рабочий стол"
            textSize = 14f
            setTextColor(Color.parseColor("#94A3B8"))
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 40)
        }

        val groupLabel = TextView(this).apply {
            text = "Твоя группа:"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#E2E8F0"))
            setPadding(0, 0, 0, 12)
        }

        val spinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                allGroups
            )
            val idx = allGroups.indexOf(savedGroup)
            if (idx >= 0) setSelection(idx)
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(24, 24, 24, 24)
        }

        val urlLabel = TextView(this).apply {
            text = "Адрес сервера бота (Render):"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#E2E8F0"))
            setPadding(0, 36, 0, 12)
        }

        val urlInput = EditText(this).apply {
            setText(savedUrl)
            hint = "https://твой-бот.onrender.com"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#64748B"))
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(28, 28, 28, 28)
            isSingleLine = true
        }

        val saveBtn = Button(this).apply {
            text = "Сохранить и обновить виджет"
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#D91E36"))
                cornerRadius = 28f
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 44
            }
        }

        val pinBtn = Button(this).apply {
            text = "Добавить виджет на экран"
            setTextColor(Color.WHITE)
            textSize = 15f
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E293B"))
                cornerRadius = 28f
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 20
            }
        }

        saveBtn.setOnClickListener {
            val selectedGroup = spinner.selectedItem.toString()
            val enteredUrl = urlInput.text.toString().trim()
            prefs.edit()
                .putString("group", selectedGroup)
                .putString("server_url", enteredUrl)
                .apply()
            RmtWidgetProvider.refreshAll(this)
            Toast.makeText(this, "Сохранено: $selectedGroup! Виджет обновлён.", Toast.LENGTH_SHORT).show()
        }

        pinBtn.setOnClickListener {
            saveBtn.performClick()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val appWidgetManager = getSystemService(AppWidgetManager::class.java)
                val myProvider = ComponentName(this, RmtWidgetProvider::class.java)
                if (appWidgetManager != null && appWidgetManager.isRequestPinAppWidgetSupported) {
                    appWidgetManager.requestPinAppWidget(myProvider, null, null)
                } else {
                    Toast.makeText(this, "Удерживай палец на пустом месте рабочего стола -> Виджеты -> РМТ", Toast.LENGTH_LONG).show()
                }
            } else {
                Toast.makeText(this, "Добавь виджет через меню виджетов рабочего стола", Toast.LENGTH_LONG).show()
            }
        }

        container.addView(logoView)
        container.addView(title)
        container.addView(subtitle)
        container.addView(groupLabel)
        container.addView(spinner)
        container.addView(urlLabel)
        container.addView(urlInput)
        container.addView(saveBtn)
        container.addView(pinBtn)
        root.addView(container)
        setContentView(root)
    }
}
