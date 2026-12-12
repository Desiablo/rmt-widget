package ru.rmt.widget

import org.json.JSONObject

data class TeacherInfo(
    val fullName: String,
    val shortName: String,
    val role: String,
    val subjects: String
) {
    val surname: String
        get() = fullName.split(" ").firstOrNull()?.trim().orEmpty()
}

data class ExamEntry(
    val subject: String,
    val groupOrTeacher: String,
    val dateStr: String,
    val timeStr: String,
    val cab: String,
    val kind: String
)

object RmtStaticData {
    val ALL_GROUPS = listOf(
        "М-26-1", "М-26-2", "СЛ-26-1", "СЛ-26-2", "РМ-26", "Э-26", "АТ-26", "РА-26-1", "РА-26-2",
        "М-25-1", "М-25-2", "СЛ-25-1", "СЛ-25-2", "РМ-25", "Э-25", "РА-25", "АТ-25",
        "СЛ-24-1", "СЛ-24-2", "РА-24", "АТ-24-1", "АТ-24-2"
    )

    val TEACHERS = listOf(
        TeacherInfo("Овчинникова Татьяна Нургалиевна", "Овчинникова Т.Н.", "Директор", "Черчение, Инженерная графика"),
        TeacherInfo("Акимова Каролина Игоревна", "Акимова К.И.", "Мастер п/о", "МДК по профессии 11.01.01 Монтажник РЭА"),
        TeacherInfo("Балтин Михаил Аркадьевич", "Балтин М.А.", "Мастер п/о", "МДК по профессии 11.01.02 Радиомеханик"),
        TeacherInfo("Барышев Константин Александрович", "Барышев К.А.", "Преподаватель-организатор ОБЗР", "ОБЗР, Безопасность жизнедеятельности"),
        TeacherInfo("Батуева Эвелина Евгеньевна", "Батуева Э.Е.", "Мастер п/о", "МДК по профессии 11.01.01 Монтажник РЭАиП"),
        TeacherInfo("Батурин Андрей Валентинович", "Батурин А.В.", "Мастер п/о", "МДК по профессии 11.01.02 Радиомеханик"),
        TeacherInfo("Булычева Ольга Михайловна", "Булычева О.М.", "Преподаватель", "Математика"),
        TeacherInfo("Волкова Раиса Николаевна", "Волкова Р.Н.", "Преподаватель", "Русский язык, Литература, Родная литература"),
        TeacherInfo("Давлятшина Марина Евгеньевна", "Давлятшина М.Е.", "Заведующая библиотекой", "Библиотека / Медиацентр"),
        TeacherInfo("Дерендяев Анатолий Николаевич", "Дерендяев А.Н.", "Мастер п/о", "Учебная практика (Мастер слесарных работ)"),
        TeacherInfo("Кайгородов Алексей Алексеевич", "Кайгородов А.А.", "Руководитель физвоспитания", "Физическая культура, ОБЗР, БЖД"),
        TeacherInfo("Иванова Елена Юрьевна", "Иванова Е.Ю.", "Мастер п/о", "МДК (Разработка ЭУИС, Радиомеханик)"),
        TeacherInfo("Князева Наталья Петровна", "Князева Н.П.", "Преподаватель", "История, Обществознание"),
        TeacherInfo("Корелина Наталья Олеговна", "Корелина Н.О.", "Преподаватель", "Математика, Информатика"),
        TeacherInfo("Красильникова Людмила Владимировна", "Красильникова Л.В.", "Преподаватель", "Химия, Биология, География"),
        TeacherInfo("Кузьмина Яна Магомедовна", "Кузьмина Я.М.", "Зам. директора по УПР", "МДК (Слесарные работы, Аддитивные технологии)"),
        TeacherInfo("Кулахметова Наталья Николаевна", "Кулахметова Н.Н.", "Преподаватель", "Иностранный язык"),
        TeacherInfo("Макшаков Павел Николаевич", "Макшаков П.Н.", "Мастер п/о", "МДК (Монтажник РЭАиП, Разработка ЭУИС)"),
        TeacherInfo("Маноли Елена Евгеньевна", "Маноли Е.Е.", "Преподаватель", "Физическая культура"),
        TeacherInfo("Масленникова Мария Рудольфовна", "Масленникова М.Р.", "Преподаватель", "История, Обществознание, Английский язык"),
        TeacherInfo("Мартынова Ираида Михайловна", "Мартынова И.М.", "Преподаватель", "Физика"),
        TeacherInfo("Михайленко Дарья Александровна", "Михайленко Д.А.", "Зам. директора по УР", "Информатика"),
        TeacherInfo("Мозжерина Татьяна Николаевна", "Мозжерина Т.Н.", "Зам. директора по УВР", "Основы предпринимательства"),
        TeacherInfo("Никитина Наталия Васильевна", "Никитина Н.В.", "Мастер п/о", "МДК (Электромонтер по РОЭ), Бережливое пр-во"),
        TeacherInfo("Норлусинян Арина Дмитриевна", "Норлусинян А.Д.", "Преподаватель", "Информатика, Инженерная графика, Допуски и посадки"),
        TeacherInfo("Овечкина Ольга Павловна", "Овечкина О.П.", "Преподаватель", "Техническая механика, Метрология, Проектная деят."),
        TeacherInfo("Ошвинцева Полина Игоревна", "Ошвинцева П.И.", "Педагог-психолог", "Психология общения"),
        TeacherInfo("Перминова Марина Владимировна", "Перминова М.В.", "Мастер п/о", "Основы финансовой грамотности"),
        TeacherInfo("Попова Руслана Сергеевна", "Попова Р.С.", "Преподаватель", "Иностранный язык"),
        TeacherInfo("Семенова Елена Вениаминовна", "Семенова Е.В.", "Преподаватель", "Информатика"),
        TeacherInfo("Тюкина Анна Игоревна", "Тюкина А.И.", "Преподаватель", "Русский язык, Литература"),
        TeacherInfo("Харин Александр Александрович", "Харин А.А.", "Преподаватель", "Физическая культура"),
        TeacherInfo("Чиркова Ирина Игоревна", "Чиркова И.И.", "Методист", "История, Основы проектной деятельности")
    )

    val BELLS_MON = listOf(
        Triple("Линейка", "08:10 – 08:25", "Общий сбор"),
        Triple("Классный час", "08:30 – 08:55", "Разговоры о важном"),
        Triple("1 пара", "09:05 – 10:40", "Перемена 09:50–09:55"),
        Triple("2 пара", "10:40 – 13:10", "Обеды: 10:40 / 11:00 / 12:05"),
        Triple("3 пара", "13:20 – 14:55", "Перемена 14:05–14:10"),
        Triple("4 пара", "15:05 – 16:15", "Окончание дня")
    )

    val BELLS_TUE_FRI = listOf(
        Triple("1 пара", "08:10 – 09:45", "Перемена 08:55–09:00"),
        Triple("2 пара", "09:55 – 12:05", "Обеды: 10:40 / 11:00 / 12:05"),
        Triple("3 пара", "12:25 – 14:00", "Перемена 13:10–13:15"),
        Triple("4 пара", "14:10 – 15:45", "Перемена 14:55–15:00"),
        Triple("5 пара", "15:55 – 17:05", "Окончание дня")
    )

    val BELLS_SAT = listOf(
        Triple("1 пара", "08:10 – 09:20", "Сокращённый формат"),
        Triple("2 пара", "09:30 – 10:40", "Перемена 10 мин"),
        Triple("3 пара", "10:50 – 12:00", "Перемена 10 мин"),
        Triple("4 пара", "12:10 – 13:20", "Окончание субботы")
    )

    fun findTeacherByNameOrSurname(query: String?): TeacherInfo? {
        val norm = query?.trim()?.lowercase().orEmpty()
        if (norm.isEmpty()) return null
        return TEACHERS.firstOrNull { it.fullName.lowercase() == norm || it.shortName.lowercase() == norm }
            ?: TEACHERS.firstOrNull { it.surname.lowercase() == norm }
            ?: TEACHERS.firstOrNull { it.fullName.lowercase().contains(norm) }
    }

    fun collectTeacherLessonsForDay(
        appData: JSONObject?,
        teacherSurname: String,
        dayKey: String = "today"
    ): List<JSONObject> {
        val cleanSurname = teacherSurname.trim().lowercase()
        if (appData == null || cleanSurname.length < 3) return emptyList()

        val sourceObj = if (dayKey == "tomorrow") {
            appData.optJSONObject("allGroupsTomorrow") ?: appData.optJSONObject("allGroupsToday")
        } else {
            appData.optJSONObject("allGroupsToday") ?: appData.optJSONObject("allGroupsTomorrow")
        } ?: return emptyList()

        val result = mutableListOf<JSONObject>()
        val keys = sourceObj.keys()
        while (keys.hasNext()) {
            val grpName = keys.next()
            val arr = sourceObj.optJSONArray(grpName) ?: continue
            for (i in 0 until arr.length()) {
                val lesson = arr.optJSONObject(i) ?: continue
                val raw = lesson.optString("raw", "").lowercase()
                val title = lesson.optString("title", "").lowercase()
                if (raw.contains(cleanSurname) || title.contains(cleanSurname)) {
                    val copy = JSONObject(lesson.toString())
                    val existingTitle = copy.optString("title", "")
                    if (!existingTitle.startsWith("$grpName •")) {
                        copy.put("title", if (existingTitle.isNotEmpty()) "$grpName • $existingTitle" else grpName)
                    }
                    copy.put("groupName", grpName)
                    result.add(copy)
                }
            }
        }

        return result.sortedWith(
            compareBy<JSONObject> { it.optInt("num", 99) }
                .thenBy { it.optString("timeStart", "99:99") }
                .thenBy { it.optString("groupName", "") }
        )
    }

    fun parseExamsFromAppData(appData: JSONObject?, groupFilter: String? = null): List<ExamEntry> {
        if (appData == null) return emptyList()
        val array = appData.optJSONArray("exams") ?: return emptyList()
        val out = mutableListOf<ExamEntry>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val grp = obj.optString("group", obj.optString("groupOrTeacher", "")).trim()
            if (!groupFilter.isNullOrBlank() && grp.isNotEmpty() && !grp.equals(groupFilter, ignoreCase = true)) {
                continue
            }
            val subject = obj.optString("subject", obj.optString("title", "Экзамен / консультация")).trim()
            val dateStr = obj.optString("dateStr", obj.optString("date", "")).trim()
            val timeStr = obj.optString("time", obj.optString("timeStart", "")).trim()
            val cab = obj.optString("cab", obj.optString("room", "")).trim()
            val kind = obj.optString("kind", obj.optString("type", "Экзамен")).trim()
            out.add(ExamEntry(subject, grp, dateStr, timeStr, cab, kind))
        }
        return out
    }
}
