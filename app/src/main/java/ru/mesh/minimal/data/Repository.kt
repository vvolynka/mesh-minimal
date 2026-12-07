package ru.mesh.minimal.data

import java.time.LocalDate

interface MeshRepository {
    suspend fun profile(): Profile

    suspend fun schedule(date: LocalDate): List<Lesson>

    suspend fun homeworks(from: LocalDate, to: LocalDate): List<Homework>

    suspend fun marks(from: LocalDate, to: LocalDate): List<Mark>

    suspend fun subjectMarks(): List<SubjectSummary>

    suspend fun setHomeworkDone(item: Homework, done: Boolean)

    suspend fun uploadLessonPhotos(lessonScheduleItemId: Long, photos: List<LessonPhotoFile>)

    suspend fun downloadAttachment(url: String): DownloadedFile

    suspend fun launchCdz(homeworkEntryId: Long, materialId: String): String

    suspend fun cdzResult(homeworkEntryId: Long, materialId: String): CdzResult?

    suspend fun olympiads(mine: Boolean): List<Olympiad>

    suspend fun olympiadExtra(id: String): OlympiadExtra

    suspend fun portfolio(): PortfolioData
}

class RemoteRepository(
    private val api: MeshApi,
    private val token: String,
    private val studentId: Long,
    private val personId: String = "",
    private val cookies: String = "",
) : MeshRepository {

    override suspend fun profile(): Profile = api.profile(token)

    override suspend fun schedule(date: LocalDate): List<Lesson> =
        api.schedule(token, studentId, date)

    override suspend fun homeworks(from: LocalDate, to: LocalDate): List<Homework> =
        api.homeworks(token, studentId, from, to)

    override suspend fun marks(from: LocalDate, to: LocalDate): List<Mark> =
        api.marks(token, studentId, from, to)

    override suspend fun subjectMarks(): List<SubjectSummary> =
        api.subjectMarks(token, studentId)

    override suspend fun setHomeworkDone(item: Homework, done: Boolean) =
        api.setHomeworkDone(token, item, done)

    override suspend fun uploadLessonPhotos(
        lessonScheduleItemId: Long,
        photos: List<LessonPhotoFile>,
    ) = api.uploadLessonPhotos(token, studentId, lessonScheduleItemId, photos)

    override suspend fun downloadAttachment(url: String): DownloadedFile =
        api.downloadAttachment(token, url, cookies)

    override suspend fun launchCdz(homeworkEntryId: Long, materialId: String): String =
        api.launchMaterial(token, studentId, homeworkEntryId, materialId, cookies)

    override suspend fun cdzResult(homeworkEntryId: Long, materialId: String): CdzResult? =
        api.cdzResult(token, studentId, personId, homeworkEntryId, materialId, cookies)

    override suspend fun olympiads(mine: Boolean): List<Olympiad> =
        api.olympiads(token, mine)

    override suspend fun olympiadExtra(id: String): OlympiadExtra =
        api.olympiadExtra(token, id)

    override suspend fun portfolio(): PortfolioData =
        api.portfolio(token, personId)
}
