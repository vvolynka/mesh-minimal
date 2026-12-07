package ru.mesh.minimal.data

import java.net.URLEncoder
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Демонстрационные данные: приложение можно посмотреть без токена МЭШ.
 * Всё генерируется детерминированно относительно текущей даты.
 */
class DemoRepository : MeshRepository {

    override suspend fun profile(): Profile = DemoData.profile

    override suspend fun schedule(date: LocalDate): List<Lesson> = DemoData.schedule(date)

    override suspend fun homeworks(from: LocalDate, to: LocalDate): List<Homework> =
        DemoData.homeworks(from, to)

    override suspend fun marks(from: LocalDate, to: LocalDate): List<Mark> =
        DemoData.marks(from, to)

    override suspend fun subjectMarks(): List<SubjectSummary> = DemoData.subjectSummaries()

    override suspend fun setHomeworkDone(item: Homework, done: Boolean) =
        DemoData.setDone(item.id, done)

    override suspend fun uploadLessonPhotos(
        lessonScheduleItemId: Long,
        photos: List<LessonPhotoFile>,
    ) {
        kotlinx.coroutines.delay(900)
    }

    override suspend fun downloadAttachment(url: String): DownloadedFile =
        throw MeshApi.MeshException(
            400,
            "demo-attachment",
            "В демо-режиме вложения недоступны. Войдите с токеном МЭШ.",
        )

    override suspend fun launchCdz(homeworkEntryId: Long, materialId: String): String {
        kotlinx.coroutines.delay(250)
        return DemoData.cdzPage()
    }

    override suspend fun cdzResult(
        homeworkEntryId: Long,
        materialId: String,
    ): CdzResult? {
        kotlinx.coroutines.delay(180)
        return when (kotlin.math.abs(materialId.hashCode()) % 3) {
            0 -> CdzResult(
                started = true,
                done = true,
                score = 4.0,
                maxScore = 5.0,
                attempts = 1,
            )

            1 -> CdzResult(started = true, done = false, attempts = 1)
            else -> CdzResult()
        }
    }

    override suspend fun olympiads(mine: Boolean): List<Olympiad> =
        DemoData.olympiads(mine)

    override suspend fun olympiadExtra(id: String): OlympiadExtra =
        DemoData.olympiadExtra(id)

    override suspend fun portfolio(): PortfolioData = DemoData.portfolio()
}

object DemoData {

    val profile: Profile = Profile(
        parentName = "Мария Петрова",
        children = listOf(
            Child(
                id = 1L,
                personId = "demo-person",
                name = "Иван Петров",
                firstName = "Иван",
                className = "8 «Б»",
                schoolName = "ГБОУ Школа № 1234",
            )
        ),
    )

    private data class SubjectInfo(
        val name: String,
        val teacher: String,
        val room: String,
        val homework: List<String>,
    )

    private val subjects = listOf(
        SubjectInfo("Алгебра", "Смирнова А. П.", "204", listOf("№ 245–248, стр. 76", "Повторить формулы сокращённого умножения", "Решить вариант 3 из сборника")),
        SubjectInfo("Геометрия", "Смирнова А. П.", "204", listOf("§ 12, задачи 3–5", "Построить сечения по карточке", "Выучить теорему о средней линии")),
        SubjectInfo("Русский язык", "Кузнецова Е. В.", "118", listOf("Упражнение 212, стр. 118", "Повторить правописание НЕ и НИ", "Написать изложение по плану")),
        SubjectInfo("Литература", "Кузнецова Е. В.", "118", listOf("Прочитать главу 4, ответить на вопросы", "Выучить стихотворение наизусть", "Подготовить характеристику героя")),
        SubjectInfo("История", "Орлов Д. С.", "301", listOf("§ 14, вопросы 1–5 письменно", "Заполнить контурную карту", "Подготовить сообщение о реформах")),
        SubjectInfo("Обществознание", "Орлов Д. С.", "301", listOf("§ 8, выписать определения", "Составить план ответа по теме", "Привести примеры из жизни")),
        SubjectInfo("Английский язык", "Белова М. И.", "215", listOf("Выучить слова Unit 3", "Упр. 5, стр. 84 письменно", "Пересказать текст My School")),
        SubjectInfo("Физика", "Громов И. А.", "310", listOf("§ 22, задачи 4–6", "Подготовить отчёт по лабораторной", "Выучить формулы силы тока")),
        SubjectInfo("Химия", "Соколова Н. Ю.", "312", listOf("§ 17, задачи 1–3", "Составить уравнения реакций", "Выучить таблицу растворимости")),
        SubjectInfo("Биология", "Лебедева О. К.", "308", listOf("§ 19, заполнить таблицу", "Подготовить сообщение о клетке", "Ответить на вопросы после параграфа")),
        SubjectInfo("География", "Морозов П. В.", "305", listOf("Нанести объекты на карту", "§ 11, вопросы 2–4", "Составить описание страны")),
        SubjectInfo("Информатика", "Волков С. А.", "402", listOf("Написать программу на Python", "Перевести числа в двоичную систему", "Подготовиться к практической")),
        SubjectInfo("Физкультура", "Зайцев А. Н.", "Спортзал", listOf("Комплекс упражнений № 2", "Подготовить доклад о виде спорта")),
        SubjectInfo("ОБЖ", "Зайцев А. Н.", "105", listOf("§ 6, ответить на вопросы", "Составить памятку по безопасности")),
    )

    private val byName: Map<String, SubjectInfo> = subjects.associateBy { it.name }

    private val templates: Map<DayOfWeek, List<String>> = mapOf(
        DayOfWeek.MONDAY to listOf("Алгебра", "Русский язык", "Английский язык", "История", "Физика", "Физкультура"),
        DayOfWeek.TUESDAY to listOf("Геометрия", "Литература", "Биология", "Английский язык", "Информатика", "ОБЖ"),
        DayOfWeek.WEDNESDAY to listOf("Русский язык", "Алгебра", "Химия", "География", "История", "Литература"),
        DayOfWeek.THURSDAY to listOf("Физика", "Геометрия", "Английский язык", "Обществознание", "Биология", "Физкультура"),
        DayOfWeek.FRIDAY to listOf("Алгебра", "Русский язык", "Литература", "Информатика", "Химия", "История"),
        DayOfWeek.SATURDAY to listOf("География", "Биология", "Физкультура", "ОБЖ"),
        DayOfWeek.SUNDAY to emptyList(),
    )

    private val times = listOf(
        LocalTime.of(8, 30) to LocalTime.of(9, 15),
        LocalTime.of(9, 25) to LocalTime.of(10, 10),
        LocalTime.of(10, 30) to LocalTime.of(11, 15),
        LocalTime.of(11, 25) to LocalTime.of(12, 10),
        LocalTime.of(12, 30) to LocalTime.of(13, 15),
        LocalTime.of(13, 25) to LocalTime.of(14, 10),
    )

    private fun today(): LocalDate = LocalDate.now()

    // ------------------------------------------------------------------ оценки --

    private val marksByDate: Map<LocalDate, List<Mark>> by lazy {
        val result = mutableMapOf<LocalDate, List<Mark>>()
        val start = today().minusDays(120)
        var offset = 0L
        while (true) {
            val date = start.plusDays(offset)
            if (date.isAfter(today())) break
            result[date] = generateMarks(date)
            offset += 1
        }
        result
    }

    private fun generateMarks(date: LocalDate): List<Mark> {
        if (date.dayOfWeek == DayOfWeek.SUNDAY) return emptyList()
        val random = Random(date.toEpochDay() * 31 + 7)
        val lessons = scheduleSubjectNames(date)
        if (lessons.isEmpty()) return emptyList()
        val count = when {
            date == today() -> 2
            random.nextInt(100) < 35 -> 0
            random.nextInt(100) < 70 -> 1
            else -> 2
        }
        val marks = mutableListOf<Mark>()
        repeat(count) { index ->
            val subject = lessons[random.nextInt(lessons.size)]
            val roll = random.nextInt(100)
            val value = when {
                roll < 48 -> "5"
                roll < 86 -> "4"
                roll < 97 -> "3"
                else -> "2"
            }
            val control = when (random.nextInt(100)) {
                in 0..14 -> "Контрольная работа"
                in 15..34 -> "Самостоятельная работа"
                in 35..69 -> "Ответ на уроке"
                else -> "Домашняя работа"
            }
            marks += Mark(
                id = "${date}-${subject}-$index",
                value = value,
                subject = subject,
                subjectId = subject,
                date = date,
                controlForm = control,
                weight = if (control == "Контрольная работа") 2.0 else 1.0,
                comment = if (random.nextInt(100) < 12) "Хорошая работа на уроке" else null,
                isExam = control == "Контрольная работа" && random.nextInt(100) < 25,
            )
        }
        return marks.sortedBy { it.subject }
    }

    fun marks(from: LocalDate, to: LocalDate): List<Mark> {
        val result = mutableListOf<Mark>()
        var date = from
        while (!date.isAfter(to)) {
            marksByDate[date]?.let { result += it }
            date = date.plusDays(1)
        }
        return result.sortedByDescending { it.date }
    }

    // ---------------------------------------------------------------- домашние --

    private val homeworksByDate: Map<LocalDate, List<Homework>> by lazy {
        val result = mutableMapOf<LocalDate, List<Homework>>()
        val start = today().minusDays(21)
        var offset = 0L
        while (true) {
            val date = start.plusDays(offset)
            if (date.isAfter(today().plusDays(28))) break
            result[date] = generateHomeworks(date)
            offset += 1
        }
        result
    }

    private val doneOverrides = mutableMapOf<String, Boolean>()

    private fun generateHomeworks(date: LocalDate): List<Homework> {
        val names = scheduleSubjectNames(date)
        if (names.isEmpty()) return emptyList()
        val random = Random(date.toEpochDay() * 17 + 3)
        val count = if (date == today()) 3 else random.nextInt(1, 4).coerceAtMost(names.size)
        val chosen = names.shuffled(random).take(count)
        return chosen.mapIndexed { index, name ->
            val subject = byName[name] ?: return@mapIndexed null
            val variant = subject.homework[random.nextInt(subject.homework.size)]
            val entryId = date.toEpochDay() * 100 + index
            val cdzMaterials = if (index == 0 && name in cdzSubjects) {
                listOf(
                    CdzMaterial(
                        id = "demo-cdz-$entryId",
                        uuid = "demo-cdz-$entryId",
                        title = "$name: цифровое задание",
                        type = "test_task_binding",
                        typeName = "Тренировочное задание",
                        partner = "МЭШ",
                    )
                )
            } else {
                emptyList()
            }
            val attachments = if (index == 1) {
                listOf(
                    HomeworkAttachment(
                        name = "Памятка.pdf",
                        url = "https://school.mos.ru/demo/pamyatka.pdf",
                        mimeType = "application/pdf",
                    )
                )
            } else {
                emptyList()
            }
            Homework(
                id = "$date-$name",
                entryStudentId = entryId,
                subject = name,
                subjectId = name.hashCode().toLong(),
                description = variant,
                date = date,
                assignedOn = date.minusDays(1),
                isDone = date.isBefore(today()) && random.nextInt(100) < 45,
                type = "LESSON",
                attachments = attachments,
                cdzMaterials = cdzMaterials,
                homeworkEntryId = entryId,
            )
        }.filterNotNull()
    }

    private val cdzSubjects = setOf("Алгебра", "Геометрия", "Физика", "Информатика")

    fun homeworks(from: LocalDate, to: LocalDate): List<Homework> {
        val result = mutableListOf<Homework>()
        var date = from
        while (!date.isAfter(to)) {
            homeworksByDate[date]?.forEach { result += it.copy(isDone = doneOverrides[it.id] ?: it.isDone) }
            date = date.plusDays(1)
        }
        return result.sortedWith(compareBy<Homework> { it.date }.thenBy { it.subject })
    }

    fun setDone(id: String, done: Boolean) {
        doneOverrides[id] = done
    }

    // ------------------------------------------------------------------ расписание --

    private fun scheduleSubjectNames(date: LocalDate): List<String> {
        if (date.dayOfWeek == DayOfWeek.SUNDAY) return emptyList()
        return templates[date.dayOfWeek].orEmpty()
    }

    fun schedule(date: LocalDate): List<Lesson> {
        val names = scheduleSubjectNames(date)
        if (names.isEmpty()) return emptyList()
        val dateMarks = marksByDate[date].orEmpty()
        val dateHomeworks = homeworksByDate[date].orEmpty()
        return names.mapIndexed { index, name ->
            val info = byName[name] ?: SubjectInfo(name, "", "", emptyList())
            val (begin, end) = times[index % times.size]
            Lesson(
                id = "$date-$name-$index",
                scheduleItemId = 900_000L + date.toEpochDay() * 10 + index,
                number = index + 1,
                subject = name,
                begin = begin,
                end = end,
                room = info.room,
                teacher = info.teacher,
                topic = topicFor(name, date),
                marks = dateMarks.filter { it.subject == name }.map { it.value },
                homework = dateHomeworks.firstOrNull { it.subject == name }?.description,
                isControl = dateMarks.any { it.subject == name && it.controlForm == "Контрольная работа" },
            )
        }
    }

    private fun topicFor(subject: String, date: LocalDate): String {
        val topics = when (subject) {
            "Алгебра" -> listOf("Квадратные уравнения", "Теорема Виета", "Дробно-рациональные выражения")
            "Геометрия" -> listOf("Подобие треугольников", "Теорема Пифагора", "Векторы на плоскости")
            "Русский язык" -> listOf("Обособленные члены предложения", "Правописание приставок", "Сложноподчинённое предложение")
            "Литература" -> listOf("А. С. Пушкин. «Капитанская дочка»", "М. Ю. Лермонтов. Лирика", "Н. В. Гоголь. «Ревизор»")
            "История" -> listOf("Россия при Петре I", "Реформы Александра II", "Великие географические открытия")
            "Физика" -> listOf("Электрический ток", "Закон Ома", "Магнитное поле")
            "Химия" -> listOf("Периодический закон", "Химические реакции", "Кислоты и основания")
            "Биология" -> listOf("Строение клетки", "Обмен веществ", "Нервная система")
            "Английский язык" -> listOf("Present Perfect", "My future profession", "Travelling")
            "Информатика" -> listOf("Алгоритмы и исполнители", "Системы счисления", "Основы Python")
            "География" -> listOf("Климатические пояса", "Население России", "Мировое хозяйство")
            else -> listOf("Тема урока", "Повторение", "Практическая работа")
        }
        return topics[(date.toEpochDay() % topics.size).toInt()]
    }

    // ---------------------------------------------------------------- итоговые --

    fun subjectSummaries(): List<SubjectSummary> {
        val all = marksByDate.values.flatten()
        return subjects.map { subject ->
            val subjectMarks = all.filter { it.subject == subject.name }.sortedByDescending { it.date }
            val numeric = subjectMarks.mapNotNull { it.value.toDoubleOrNull() }
            val average = if (numeric.isEmpty()) null else numeric.average()
            SubjectSummary(
                id = subject.name,
                name = subject.name,
                average = average,
                yearMark = average?.roundToInt()?.coerceIn(2, 5)?.toString(),
                periods = listOf(
                    PeriodMark(
                        title = "I триместр",
                        value = average?.roundToInt()?.coerceIn(2, 5)?.toString(),
                        marks = subjectMarks,
                    )
                ),
                marks = subjectMarks,
            )
        }
    }

    fun lessonCount(date: LocalDate): Int = scheduleSubjectNames(date).size

    // -------------------------------------------------------------- олимпиады --

    private data class DemoContest(
        val id: String,
        val name: String,
        val subject: String,
        val stage: String,
        val startOffset: Long,
        val finishOffset: Long,
        val mine: Boolean,
        val mark: Double?,
        val maxMark: Double?,
        val passed: Int?,
        val total: Int?,
        val reward: String?,
        val description: String,
    )

    private val demoContests = listOf(
        DemoContest(
            id = "demo-olympiad-1",
            name = "Всероссийская олимпиада школьников по математике",
            subject = "Математика",
            stage = "Школьный этап",
            startOffset = -45,
            finishOffset = -43,
            mine = true,
            mark = 21.0,
            maxMark = 25.0,
            passed = 8,
            total = 10,
            reward = "Призёр",
            description = "Школьный этап Всероссийской олимпиады школьников по математике. " +
                "Задания включают алгебру, геометрию и задачи повышенной сложности.",
        ),
        DemoContest(
            id = "demo-olympiad-2",
            name = "Московская олимпиада школьников по информатике",
            subject = "Информатика",
            stage = "Региональный этап",
            startOffset = -3,
            finishOffset = 12,
            mine = true,
            mark = null,
            maxMark = null,
            passed = null,
            total = null,
            reward = null,
            description = "Региональный этап Московской олимпиады школьников по информатике. " +
                "Тур проходит в два дня, задания проверяются автоматически.",
        ),
        DemoContest(
            id = "demo-olympiad-3",
            name = "Олимпиада «Ломоносов» по физике",
            subject = "Физика",
            stage = "Отборочный этап",
            startOffset = 8,
            finishOffset = 28,
            mine = false,
            mark = null,
            maxMark = null,
            passed = null,
            total = null,
            reward = null,
            description = "Отборочный этап олимпиады «Ломоносов» по физике. " +
                "Выполняется дистанционно, доступ к заданиям открывается в день тура.",
        ),
        DemoContest(
            id = "demo-olympiad-4",
            name = "Всероссийская олимпиада школьников по русскому языку",
            subject = "Русский язык",
            stage = "Муниципальный этап",
            startOffset = 18,
            finishOffset = 19,
            mine = true,
            mark = null,
            maxMark = null,
            passed = null,
            total = null,
            reward = null,
            description = "Муниципальный этап ВсОШ по русскому языку. " +
                "Включает задания по орфографии, пунктуации и работе с текстом.",
        ),
        DemoContest(
            id = "demo-olympiad-5",
            name = "Олимпиада «Высшая проба» по обществознанию",
            subject = "Обществознание",
            stage = "Отборочный этап",
            startOffset = -80,
            finishOffset = -60,
            mine = true,
            mark = 78.0,
            maxMark = 100.0,
            passed = 18,
            total = 25,
            reward = "Победитель",
            description = "Отборочный этап олимпиады «Высшая проба» по обществознанию. " +
                "Задания проверяют знание общества, права и экономики.",
        ),
        DemoContest(
            id = "demo-olympiad-6",
            name = "Олимпиада «Физтех» по физике",
            subject = "Физика",
            stage = "Заключительный этап",
            startOffset = -150,
            finishOffset = -140,
            mine = false,
            mark = 64.0,
            maxMark = 100.0,
            passed = 5,
            total = 8,
            reward = "Призёр",
            description = "Заключительный этап олимпиады «Физтех» по физике. " +
                "Задачи олимпиадного уровня по механике, термодинамике и электричеству.",
        ),
    )

    fun olympiads(mine: Boolean): List<Olympiad> {
        val current = today()
        return demoContests
            .filter { !mine || it.mine }
            .map { contest ->
                val start = current.plusDays(contest.startOffset)
                val finish = current.plusDays(contest.finishOffset)
                Olympiad(
                    id = contest.id,
                    name = contest.name,
                    subject = contest.subject,
                    stage = contest.stage,
                    startAt = start,
                    finishAt = finish,
                    status = when {
                        finish.isBefore(current) -> OlympiadStatus.Completed
                        start.isAfter(current) -> OlympiadStatus.Upcoming
                        else -> OlympiadStatus.Current
                    },
                    team = false,
                    recommended = contest.mine && contest.mark != null,
                )
            }
            .sortedWith(
                compareBy<Olympiad> {
                    when (it.status) {
                        OlympiadStatus.Current -> 0
                        OlympiadStatus.Upcoming -> 1
                        OlympiadStatus.Completed -> 2
                        OlympiadStatus.Unknown -> 3
                    }
                }.thenBy {
                    if (it.status == OlympiadStatus.Completed) {
                        -(it.startAt?.toEpochDay() ?: 0L)
                    } else {
                        it.startAt?.toEpochDay() ?: Long.MAX_VALUE
                    }
                }
            )
    }

    fun olympiadExtra(id: String): OlympiadExtra {
        val contest = demoContests.firstOrNull { it.id == id } ?: return OlympiadExtra()
        val result = if (contest.mark != null) {
            OlympiadResult(
                mark = contest.mark,
                maxMark = contest.maxMark,
                passed = contest.passed,
                total = contest.total,
                reward = contest.reward,
                participation = "В основном зачёте",
                portfolioInfo = "Результат подтверждён и добавлен в портфолио.",
                finishedAt = today().plusDays(contest.finishOffset),
            )
        } else {
            null
        }
        return OlympiadExtra(description = contest.description, result = result)
    }

    // -------------------------------------------------------------- портфолио --

    private data class DemoPortfolioEvent(
        val id: String,
        val name: String,
        val result: String?,
        val offset: Long,
        val subject: String,
        val stage: String,
        val level: String,
        val status: String,
    )

    private val demoEvents = listOf(
        DemoPortfolioEvent(
            "ev-1",
            "Всероссийская олимпиада школьников по математике",
            "Победитель",
            -43,
            "Математика",
            "Школьный этап",
            "Школьный",
            "В основном зачёте",
        ),
        DemoPortfolioEvent(
            "ev-2",
            "Московская олимпиада школьников по информатике",
            "48 / 50",
            -200,
            "Информатика",
            "Региональный этап",
            "Региональный",
            "В основном зачёте",
        ),
        DemoPortfolioEvent(
            "ev-3",
            "Олимпиада «Ломоносов» по физике",
            "Призёр",
            -300,
            "Физика",
            "Отборочный этап",
            "Всероссийский",
            "В основном зачёте",
        ),
        DemoPortfolioEvent(
            "ev-4",
            "Конкурс «Школа реальных дел»",
            "Финалист",
            -100,
            "Проектная деятельность",
            "Городской этап",
            "Городской",
            "Финалист",
        ),
        DemoPortfolioEvent(
            "ev-5",
            "Всероссийская олимпиада школьников по русскому языку",
            "42 / 50",
            -430,
            "Русский язык",
            "Школьный этап",
            "Школьный",
            "В основном зачёте",
        ),
    )

    private data class DemoReward(
        val id: String,
        val entityId: String,
        val name: String,
        val status: String,
        val offset: Long,
    )

    private val demoRewards = listOf(
        DemoReward("rw-1", "ev-1", "Победитель", "Диплом I степени", -43),
        DemoReward("rw-2", "ev-3", "Призёр", "Диплом II степени", -300),
        DemoReward("rw-3", "ev-4", "Финалист", "Сертификат финалиста", -100),
    )

    private data class DemoDiagnostic(
        val subject: String,
        val name: String?,
        val percent: Double,
        val offset: Long,
        val level: String,
        val mark: String?,
        val note: String,
        val yearsAgo: Int = 0,
    )

    private val demoDiagnostics = listOf(
        DemoDiagnostic(
            "Математика",
            "Диагностика по математике",
            86.0,
            -20,
            "Высокий",
            "5",
            "Уверенное владение алгеброй и геометрией.",
        ),
        DemoDiagnostic(
            "Русский язык",
            "Диагностика по русскому языку",
            74.0,
            -35,
            "Повышенный",
            "4",
            "Стоит повторить обособленные члены предложения.",
        ),
        DemoDiagnostic(
            "Информатика",
            "Диагностика по информатике",
            92.0,
            -12,
            "Высокий",
            "5",
            "Отличный результат по алгоритмам и программированию.",
        ),
        DemoDiagnostic(
            "История",
            null,
            68.0,
            -240,
            "Базовый",
            "3",
            "Рекомендуется повторить темы по XIX веку.",
            yearsAgo = 1,
        ),
        DemoDiagnostic(
            "География",
            null,
            79.0,
            -260,
            "Повышенный",
            "4",
            "Хорошее знание карты и климатических поясов.",
            yearsAgo = 1,
        ),
    )

    private fun academicYear(date: LocalDate): String {
        val start = if (date.monthValue >= 8) date.year else date.year - 1
        return "$start/${start + 1}"
    }

    fun portfolio(): PortfolioData {
        val current = today()
        val events = demoEvents.map { event ->
            PortfolioEvent(
                id = event.id,
                name = event.name,
                result = event.result,
                date = current.plusDays(event.offset),
                subject = event.subject,
                stage = event.stage,
                level = event.level,
                status = event.status,
            )
        }.sortedByDescending { it.date }

        val eventsById = events.associateBy { it.id }
        val rewards = demoRewards.mapNotNull { reward ->
            val event = eventsById[reward.entityId] ?: return@mapNotNull null
            PortfolioReward(
                id = reward.id,
                title = event.name,
                reward = reward.name,
                meta = listOfNotNull(
                    event.subject,
                    event.stage,
                    reward.status,
                ).joinToString(" · "),
                date = current.plusDays(reward.offset),
            )
        }.sortedByDescending { it.date }

        val diagnostics = demoDiagnostics.map { item ->
            Diagnostic(
                id = "${item.yearsAgo}-${item.subject}",
                subject = item.subject,
                name = item.name,
                year = academicYear(current.minusYears(item.yearsAgo.toLong())),
                date = current.plusDays(item.offset),
                percent = item.percent,
                level = item.level,
                mark = item.mark,
                note = item.note,
                url = null,
            )
        }.sortedWith(compareByDescending<Diagnostic> { it.date }.thenBy { it.subject })

        return PortfolioData(events = events, rewards = rewards, diagnostics = diagnostics)
    }

    /** Простая страница вместо настоящего ЦДЗ: демо должно показывать весь путь. */
    fun cdzPage(): String {
        val html = """
            <!doctype html>
            <html lang="ru">
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width, initial-scale=1">
              <style>
                body { margin: 0; padding: 24px 20px 40px; background: #121318; color: #e4e6ee;
                       font-family: -apple-system, Roboto, sans-serif; line-height: 1.5; }
                .tag { display: inline-block; padding: 4px 10px; border-radius: 999px;
                       background: #24324a; color: #aac7ff; font-size: 12px; }
                h2 { margin: 14px 0 6px; font-size: 21px; }
                p { color: #c3c6d2; }
                .task { margin-top: 18px; padding: 18px; border-radius: 18px; background: #1c1e26; }
                .task b { color: #aac7ff; font-size: 22px; }
                textarea { box-sizing: border-box; width: 100%; min-height: 120px; margin-top: 14px;
                           padding: 12px; border-radius: 12px; border: 1px solid #3b3f4c;
                           background: #101117; color: #e4e6ee; font-size: 15px; }
                .hint { margin-top: 14px; font-size: 13px; color: #8f94a3; }
              </style>
            </head>
            <body>
              <span class="tag">Демо · ЦДЗ</span>
              <h2>Линейные уравнения</h2>
              <p>Тренировочное задание по алгебре. Решите уравнение и запишите ответ.</p>
              <div class="task">
                <p>Найдите корень уравнения:</p>
                <b>2x + 6 = 18</b>
                <textarea placeholder="Ваш ответ…"></textarea>
                <p class="hint">В демо-режиме ответ не отправляется в МЭШ.
                Кнопка «Спросить ИИ по заданию» покажет работу помощника,
                если в профиле задан API-ключ.</p>
              </div>
            </body>
            </html>
        """.trimIndent()
        val encoded = URLEncoder.encode(html, "UTF-8").replace("+", "%20")
        return "data:text/html;charset=utf-8,$encoded"
    }
}
