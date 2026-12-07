package ru.mesh.minimal.data

import java.time.LocalDate
import java.time.LocalTime

data class Child(
    val id: Long,
    val personId: String,
    val name: String,
    val firstName: String,
    val className: String,
    val schoolName: String,
)

data class Profile(
    val parentName: String,
    val children: List<Child>,
)

data class Session(
    val token: String,
    val isDemo: Boolean,
    val parentName: String,
    val children: List<Child>,
    val selectedChildId: Long,
    val cookiesSchool: String = "",
    val cookiesUchebnik: String = "",
) {
    val child: Child?
        get() = children.firstOrNull { it.id == selectedChildId } ?: children.firstOrNull()
}

data class Lesson(
    val id: String,
    val scheduleItemId: Long? = null,
    val number: Int,
    val subject: String,
    val begin: LocalTime?,
    val end: LocalTime?,
    val room: String?,
    val teacher: String?,
    val topic: String?,
    val marks: List<String> = emptyList(),
    val homework: String? = null,
    val isControl: Boolean = false,
    val isMissed: Boolean = false,
)

data class LessonPhotoFile(
    val name: String,
    val mimeType: String,
    val bytes: ByteArray,
)

/** Вложение или цифровой материал домашнего задания. */
data class HomeworkAttachment(
    val name: String,
    val url: String,
    val mimeType: String? = null,
)

/** Материал ЦДЗ: его нельзя открыть как обычную ссылку, нужен одноразовый launch. */
data class CdzMaterial(
    val id: String,
    val uuid: String,
    val title: String,
    val type: String = "",
    val typeName: String? = null,
    val partner: String? = null,
    val description: String? = null,
)

/** Сводка попытки ЦДЗ из LRS. */
data class CdzResult(
    val started: Boolean = false,
    val done: Boolean = false,
    val score: Double? = null,
    val maxScore: Double? = null,
    val mark: Int? = null,
    val attempts: Int = 0,
    val durationSeconds: Int? = null,
    val startedAt: String? = null,
    val resultUrl: String? = null,
) {
    val isNew: Boolean
        get() = !started

    val isInProgress: Boolean
        get() = started && !done
}

data class Homework(
    val id: String,
    val entryStudentId: Long,
    val subject: String,
    val subjectId: Long,
    val description: String,
    val date: LocalDate,
    val assignedOn: LocalDate?,
    val isDone: Boolean,
    val type: String,
    val materials: List<String> = emptyList(),
    val attachments: List<HomeworkAttachment> = emptyList(),
    val cdzMaterials: List<CdzMaterial> = emptyList(),
    val homeworkEntryId: Long = -1L,
)

data class DownloadedFile(
    val bytes: ByteArray,
    val mimeType: String,
    val fileName: String?,
)

data class LlmSettings(
    val apiKey: String = "",
    val baseUrl: String = "https://api.openai.com/v1",
    val model: String = "gpt-4o-mini",
) {
    val isConfigured: Boolean
        get() = apiKey.isNotBlank() && baseUrl.isNotBlank() && model.isNotBlank()
}

data class Mark(
    val id: String,
    val value: String,
    val subject: String,
    val subjectId: String,
    val date: LocalDate,
    val controlForm: String?,
    val weight: Double,
    val comment: String?,
    val isExam: Boolean,
)

data class PeriodMark(
    val title: String,
    val value: String?,
    val marks: List<Mark>,
)

data class SubjectSummary(
    val id: String,
    val name: String,
    val average: Double?,
    val yearMark: String?,
    val periods: List<PeriodMark>,
    val marks: List<Mark>,
)

data class DiaryDay(
    val date: LocalDate,
    val lessons: List<Lesson>,
    val homeworks: List<Homework>,
    val marks: List<Mark>,
)

data class WeekSchedule(
    val days: List<Pair<LocalDate, List<Lesson>>>,
)

// ------------------------------------------------------------- олимпиады --

enum class OlympiadStatus { Current, Upcoming, Completed, Unknown }

data class Olympiad(
    val id: String,
    val name: String,
    val subject: String,
    val stage: String?,
    val startAt: LocalDate?,
    val finishAt: LocalDate?,
    val status: OlympiadStatus,
    val team: Boolean = false,
    val recommended: Boolean = false,
)

data class OlympiadResult(
    val mark: Double? = null,
    val maxMark: Double? = null,
    val passed: Int? = null,
    val total: Int? = null,
    val reward: String? = null,
    val participation: String? = null,
    val portfolioInfo: String? = null,
    val finishedAt: LocalDate? = null,
)

data class OlympiadExtra(
    val description: String? = null,
    val result: OlympiadResult? = null,
)

data class OlympiadDetails(
    val olympiad: Olympiad,
    val description: String?,
    val result: OlympiadResult?,
)

// ------------------------------------------------------------ портфолио --

data class PortfolioEvent(
    val id: String,
    val name: String,
    val result: String?,
    val date: LocalDate?,
    val subject: String?,
    val stage: String?,
    val level: String?,
    val status: String?,
)

data class PortfolioReward(
    val id: String,
    val title: String,
    val reward: String?,
    val meta: String?,
    val date: LocalDate?,
)

data class Diagnostic(
    val id: String,
    val subject: String,
    val name: String?,
    val year: String?,
    val date: LocalDate?,
    val percent: Double?,
    val level: String?,
    val mark: String?,
    val note: String?,
    val url: String?,
)

data class PortfolioData(
    val events: List<PortfolioEvent>,
    val rewards: List<PortfolioReward>,
    val diagnostics: List<Diagnostic>,
) {
    val isEmpty: Boolean
        get() = events.isEmpty() && rewards.isEmpty() && diagnostics.isEmpty()
}
