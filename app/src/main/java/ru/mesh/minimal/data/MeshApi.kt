package ru.mesh.minimal.data

import android.os.Build
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import ru.mesh.minimal.log.DebugLog
import java.io.IOException
import java.time.LocalDate
import java.util.Locale
import java.util.concurrent.TimeUnit

class MeshApi(
    private val client: OkHttpClient = defaultClient(),
) {

    private val base: HttpUrl = "https://school.mos.ru".toHttpUrl()

    class MeshException(
        val status: Int,
        val code: String,
        override val message: String,
    ) : IOException(message)

    suspend fun profile(token: String): Profile = withContext(Dispatchers.IO) {
        val json = JSONObject(execute("/api/family/web/v1/profile", token))
        parseProfile(json)
    }

    suspend fun schedule(token: String, studentId: Long, date: LocalDate): List<Lesson> =
        withContext(Dispatchers.IO) {
            val params = mapOf("student_id" to studentId.toString(), "date" to date.toString())
            val json = JSONObject(
                execute("/api/family/web/v1/schedule", token, params = params, profileId = studentId)
            )
            parseSchedule(json, date)
        }

    suspend fun homeworks(
        token: String,
        studentId: Long,
        from: LocalDate,
        to: LocalDate,
    ): List<Homework> = withContext(Dispatchers.IO) {
        val params = mapOf(
            "student_id" to studentId.toString(),
            "from" to from.toString(),
            "to" to to.toString(),
        )
        val json = JSONObject(
            execute("/api/family/web/v1/homeworks", token, params = params, profileId = studentId)
        )
        parseHomeworks(json)
    }

    suspend fun marks(
        token: String,
        studentId: Long,
        from: LocalDate,
        to: LocalDate,
    ): List<Mark> = withContext(Dispatchers.IO) {
        val params = mapOf(
            "student_id" to studentId.toString(),
            "from" to from.toString(),
            "to" to to.toString(),
        )
        val json = JSONObject(
            execute("/api/family/web/v1/marks", token, params = params, profileId = studentId)
        )
        parseMarks(json)
    }

    suspend fun subjectMarks(token: String, studentId: Long): List<SubjectSummary> =
        withContext(Dispatchers.IO) {
            val params = mapOf("student_id" to studentId.toString())
            val raw = execute(
                "/api/family/web/v1/subject_marks",
                token,
                params = params,
                profileId = studentId,
            )
            parseSubjectMarks(raw)
        }

    suspend fun setHomeworkDone(token: String, item: Homework, done: Boolean): Unit =
        withContext(Dispatchers.IO) {
            val path = "/api/family/web/v1/homeworks/${item.entryStudentId}/done"
            val method = if (done) "POST" else "DELETE"
            execute(path, token, method = method, params = mapOf("type" to item.type))
            Unit
        }

    // ------------------------------------------------------------- фото урока --

    private val lessonWorkIds = mutableMapOf<Pair<Long, Long>, Long>()

    fun resetAttachmentCache() {
        lessonWorkIds.clear()
    }

    /**
     * Прикрепляет фото выполненной работы к уроку.
     *
     * МЭШ создаёт «работу ученика» для урока, выдаёт одноразовый доступ к
     * хранилищу, принимает файл multipart-запросом и только затем привязывает
     * его к работе. Домашнее задание в этой цепочке не участвует.
     */
    suspend fun uploadLessonPhotos(
        token: String,
        studentId: Long,
        lessonScheduleItemId: Long,
        photos: List<LessonPhotoFile>,
    ): Unit = withContext(Dispatchers.IO) {
        require(studentId > 0 && lessonScheduleItemId > 0)
        if (photos.isEmpty()) return@withContext
        DebugLog.i(
            "PHOTO",
            "Прикрепление ${photos.size} фото к уроку $lessonScheduleItemId " +
                "(ученик $studentId, ${photos.sumOf { it.bytes.size } / 1024} КБ)",
        )

        val workId = lessonWorkIds.getOrPut(studentId to lessonScheduleItemId) {
            val body = JSONObject()
                .put("lesson_schedule_item_id", lessonScheduleItemId)
                .put("student_profile_id", studentId)
                .put("work_type", "INDEPENDENT_WORK")
                .put("variant", 1)
            val root = JSONObject(
                execute(
                    "/api/ej/attachments/v1/student_work",
                    token,
                    method = "POST",
                    body = body.toString(),
                    profileId = studentId,
                    subsystem = "familymp",
                    extraHeaders = diaryClientHeaders,
                )
            )
            JsonParse.double(root, "id")?.toLong()?.takeIf { it > 0 }
                ?: throw MeshException(
                    500,
                    "lesson-work",
                    "МЭШ не создал работу для этого урока. Попробуйте позже.",
                )
        }

        val attached = mutableListOf<JSONObject>()
        photos.forEachIndexed { index, photo ->
            val access = JSONObject(
                execute(
                    "/api/ej/attachments/v1/files/by_student_work/$workId/storage_access",
                    token,
                    method = "POST",
                    body = "{}",
                    profileId = studentId,
                    subsystem = "familymp",
                    extraHeaders = diaryClientHeaders,
                )
            )
            val uuid = JsonParse.string(access, "file_uuid", "uuid")
            val uploadToken = JsonParse.string(access, "token")
            val url = schoolStorageUrl(JsonParse.string(access, "file_link", "url"))
            if (uuid.isBlank() || uploadToken.isBlank() || url == null) {
                throw MeshException(
                    500,
                    "lesson-storage",
                    "Не удалось получить доступ к хранилищу фото. Попробуйте ещё раз.",
                )
            }

            uploadLessonPhotoFile(url, uploadToken, photo)
            DebugLog.d("PHOTO", "Файл ${photo.name} загружен (${photo.bytes.size / 1024} КБ)")

            attached += JSONObject()
                .put("file_uuid", uuid)
                .put("file_name", photo.name)
                .put("order_number", index + 1)
                .put("size", photo.bytes.size)
                .put("extension", photoExtension(photo))
        }

        execute(
            "/api/ej/attachments/v1/files/by_student_work/$workId",
            token,
            method = "POST",
            body = JSONObject().put("files", JSONArray(attached)).toString(),
            profileId = studentId,
            subsystem = "familymp",
            extraHeaders = diaryClientHeaders,
        )
        DebugLog.i("PHOTO", "Готово: фото прикреплены к работе урока $lessonScheduleItemId")
        Unit
    }

    private val diaryClientHeaders = mapOf("Client-Type" to "diary-mobile")

    private fun uploadLessonPhotoFile(
        url: String,
        uploadToken: String,
        photo: LessonPhotoFile,
    ) {
        val part = MultipartBody.Part.createFormData(
            "content",
            photo.name,
            photo.bytes.toRequestBody(photo.mimeType.toMediaType()),
        )
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $uploadToken")
            .header("Accept", "application/json, text/plain, */*")
            .header("User-Agent", userAgent())
            .post(MultipartBody.Builder().setType(MultipartBody.FORM).addPart(part).build())
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw MeshException(
                    if (response.code == 401) 502 else response.code,
                    "lesson-photo-upload",
                    when (response.code) {
                        401 -> "Ссылка на загрузку фото устарела. Попробуйте ещё раз."
                        413 -> "Фото слишком большое для загрузки. Выберите файл меньшего размера."
                        else -> "Не удалось загрузить фото (ошибка ${response.code})."
                    },
                )
            }
        }
    }

    private fun schoolStorageUrl(raw: String): String? {
        val url = raw.trim().toHttpUrlOrNull() ?: return null
        if (!url.isHttps || url.port != 443) return null
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
        if (url.host != "school.mos.ru" && !url.host.endsWith(".mos.ru")) return null
        return url.toString()
    }

    private fun photoExtension(photo: LessonPhotoFile): String {
        val fromName = photo.name.substringAfterLast('.', "").lowercase()
        if (fromName in photoExtensions) return fromName
        return MimeTypeMap.getSingleton().getExtensionFromMimeType(photo.mimeType)
            ?.lowercase()
            ?.takeIf { it in photoExtensions }
            ?: "jpeg"
    }

    private val photoExtensions = setOf("jpeg", "jpg", "png", "webp", "heic", "heif")

    private fun positiveLong(value: Any?): Long? = when (value) {
        is Number -> value.toLong().takeIf { it > 0 }
        is String -> value.trim().toLongOrNull()?.takeIf { it > 0 }
        else -> null
    }

    // -------------------------------------------------------------- олимпиады --

    private var olympiadSubjectsCache: Map<String, String>? = null
    private var olympiadStagesCache: Map<String, String>? = null

    suspend fun olympiads(token: String, mine: Boolean): List<Olympiad> =
        withContext(Dispatchers.IO) {
            val body = JSONObject().apply {
                put("page", JSONObject().put("number", 0).put("size", 50))
                put("searchString", "")
                put("sort", JSONObject().put("fieldName", "startAt").put("order", "DESC"))
                put("subjectIds", JSONArray())
                put("stageCodes", JSONArray())
                put("parallelIds", JSONArray())
                put("years", JSONArray())
                put("includeCurrent", true)
                put("includeFuture", true)
                put("includeCompleted", true)
                put("showParticipantContests", mine)
            }
            val root = JSONObject(
                execute(
                    "/api/contests/exec/v1/contests/overview",
                    token,
                    method = "POST",
                    body = body.toString(),
                    subsystem = "constuweb",
                    familyHeaders = false,
                )
            )
            val content = root.optJSONObject("page")?.optJSONArray("content") ?: JSONArray()
            val subjectNames = runCatching { olympiadSubjects(token) }.getOrDefault(emptyMap())
            val stageNames = runCatching { olympiadStages(token) }.getOrDefault(emptyMap())

            val result = mutableListOf<Olympiad>()
            for (i in 0 until content.length()) {
                val item = content.optJSONObject(i) ?: continue
                val name = JsonParse.string(item, "contestName", "name")
                if (name.isBlank()) continue
                val id = JsonParse.string(item, "contestId")
                    .ifBlank { flexibleId(item.opt("id")) }
                if (id.isBlank()) continue
                val start = JsonParse.date(JsonParse.string(item, "startAt", "startedAt"))
                val finish = JsonParse.date(JsonParse.string(item, "finishAt", "finishedAt"))
                val subject = namesForIds(item.optJSONArray("subjectIds"), subjectNames)
                    .ifBlank { JsonParse.string(item, "subjectName") }
                val stageCode = JsonParse.string(item, "stageCode", "stage")
                result += Olympiad(
                    id = id,
                    name = name,
                    subject = subject,
                    stage = stageNames[stageCode] ?: beautifyStage(stageCode),
                    startAt = start,
                    finishAt = finish,
                    status = olympiadStatus(
                        JsonParse.string(item, "statusCode", "status"),
                        start,
                        finish,
                    ),
                    team = JsonParse.bool(item, "teamContest"),
                    recommended = JsonParse.bool(item, "recommendationExists"),
                )
            }
            result.distinctBy { it.id }
                .sortedWith(
                    compareBy<Olympiad> { statusOrder(it.status) }
                        .thenBy {
                            if (it.status == OlympiadStatus.Completed) {
                                -(it.startAt?.toEpochDay() ?: 0L)
                            } else {
                                it.startAt?.toEpochDay() ?: Long.MAX_VALUE
                            }
                        }
                )
        }

    suspend fun olympiadExtra(token: String, id: String): OlympiadExtra =
        withContext(Dispatchers.IO) {
            val segment = safePathSegment(id)
            val detail = JSONObject(
                execute(
                    "/api/contests/exec/v1/contests/$segment",
                    token,
                    subsystem = "constuweb",
                    familyHeaders = false,
                )
            )
            val description = plainDescription(
                detail.optJSONObject("additionalInfo")?.optString("contestDescription").orEmpty()
            ).ifBlank { null }

            val result = runCatching {
                val raw = execute(
                    "/api/contests/exec/v1/contests/$segment/result",
                    token,
                    subsystem = "constuweb",
                    familyHeaders = false,
                )
                parseOlympiadResult(JSONObject(raw))
            }.getOrNull()

            OlympiadExtra(description = description, result = result)
        }

    private fun olympiadSubjects(token: String): Map<String, String> {
        olympiadSubjectsCache?.let { return it }
        val map = parseDictionary(
            execute(
                "/api/contests/exec/v1/subjects",
                token,
                subsystem = "constuweb",
                familyHeaders = false,
            )
        )
        olympiadSubjectsCache = map
        return map
    }

    private fun olympiadStages(token: String): Map<String, String> {
        olympiadStagesCache?.let { return it }
        val map = parseDictionary(
            execute(
                "/api/contests/exec/v1/contests/stages",
                token,
                subsystem = "constuweb",
                familyHeaders = false,
            )
        )
        olympiadStagesCache = map
        return map
    }

    private fun parseDictionary(raw: String): Map<String, String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyMap()
        val token = JSONTokener(trimmed).nextValue()
        val array = when (token) {
            is JSONArray -> token
            is JSONObject -> JsonParse.array(token, "content", "data", "items", "payload")
            else -> JSONArray()
        }
        val result = mutableMapOf<String, String>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val id = flexibleId(item.opt("id")).ifBlank { JsonParse.string(item, "code") }
            val name = JsonParse.string(item, "fullName", "name")
            if (id.isNotBlank() && name.isNotBlank()) result[id] = name
        }
        return result
    }

    private fun parseOlympiadResult(root: JSONObject): OlympiadResult? {
        if (!root.optBoolean("hasResult", false)) return null
        val model = root.optJSONObject("resultModel") ?: return null
        val score = model.optJSONObject("score")
        val reward = model.optJSONObject("reward")
        val participation = model.optJSONObject("participationStatus")
        return OlympiadResult(
            mark = score?.let { JsonParse.double(it, "mark") },
            maxMark = score?.let { JsonParse.double(it, "markScale") },
            passed = score?.let { JsonParse.double(it, "passedCount")?.toInt() },
            total = score?.let { JsonParse.double(it, "totalCount")?.toInt() },
            reward = reward?.let { JsonParse.string(it, "name", "code").ifBlank { null } },
            participation = participation?.let {
                JsonParse.string(it, "name", "code").ifBlank { null }
            },
            portfolioInfo = JsonParse.string(model, "portfolioInfo").ifBlank { null },
            finishedAt = JsonParse.date(JsonParse.string(model, "finishedAt")),
        )
    }

    private fun namesForIds(array: JSONArray?, dictionary: Map<String, String>): String {
        if (array == null) return ""
        val names = mutableListOf<String>()
        for (i in 0 until array.length()) {
            val id = flexibleId(array.opt(i))
            dictionary[id]?.takeIf { it.isNotBlank() }?.let { names += it }
        }
        return names.distinct().joinToString(", ")
    }

    private fun olympiadStatus(
        code: String,
        start: LocalDate?,
        finish: LocalDate?,
    ): OlympiadStatus {
        val normalized = code.uppercase()
        return when {
            normalized.contains("CURRENT") ||
                normalized.contains("PROGRESS") ||
                normalized.contains("ONGOING") -> OlympiadStatus.Current

            normalized.contains("FUTURE") ||
                normalized.contains("UPCOMING") ||
                normalized.contains("ANNOUNCE") ||
                normalized.contains("REGISTRATION") -> OlympiadStatus.Upcoming

            normalized.contains("COMPLETE") ||
                normalized.contains("FINISH") ||
                normalized.contains("PAST") ||
                normalized.contains("CLOSED") -> OlympiadStatus.Completed

            start == null -> OlympiadStatus.Unknown
            finish != null && finish.isBefore(LocalDate.now()) -> OlympiadStatus.Completed
            start.isAfter(LocalDate.now()) -> OlympiadStatus.Upcoming
            else -> OlympiadStatus.Current
        }
    }

    private fun statusOrder(status: OlympiadStatus): Int = when (status) {
        OlympiadStatus.Current -> 0
        OlympiadStatus.Upcoming -> 1
        OlympiadStatus.Completed -> 2
        OlympiadStatus.Unknown -> 3
    }

    private fun beautifyStage(code: String): String? {
        if (code.isBlank()) return null
        return when (code.uppercase()) {
            "SCHOOL" -> "Школьный этап"
            "DISTRICT" -> "Окружной этап"
            "MUNICIPAL" -> "Муниципальный этап"
            "REGIONAL" -> "Региональный этап"
            "FINAL", "FEDERAL" -> "Заключительный этап"
            "SELECTIVE", "QUALIFYING" -> "Отборочный этап"
            else -> code.replace('_', ' ').lowercase()
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }
    }

    // -------------------------------------------------------------- портфолио --

    suspend fun portfolio(token: String, fallbackPersonId: String = ""): PortfolioData =
        withContext(Dispatchers.IO) {
            try {
                loadPortfolio(token, fallbackPersonId)
            } catch (error: MeshException) {
                if (error.status == 401) throw error
                throw MeshException(
                    error.status,
                    "portfolio-unavailable",
                    "Портфолио МЭШ недоступно для этого токена. " +
                        "Войдите на school.mos.ru и скопируйте токен заново или откройте демо-режим.",
                )
            }
        }

    private fun loadPortfolio(token: String, fallbackPersonId: String): PortfolioData {
        val cookie = "aupd_token=$token; auth_flag=main; subsystem_id=4; aupd_current_role=4:1"
        fun call(path: String, params: Map<String, String> = emptyMap()): JSONObject =
            JSONObject(
                execute(
                    path,
                    token,
                    params = params,
                    subsystem = "studentportfolioweb",
                    cookie = cookie,
                    referer = "https://school.mos.ru/portfolio/student/study",
                    familyHeaders = false,
                )
            )

        val personId = runCatching {
            val data = call("/portfolio/app/portfolio/users/context/").optJSONObject("data")
            val meshId = data?.optString("meshId").orEmpty()
            meshId.ifBlank {
                data?.optJSONObject("personMeshInfo")?.optString("meshId").orEmpty()
            }
        }.getOrNull().orEmpty().ifBlank { fallbackPersonId.trim() }

        if (personId.isBlank()) {
            throw MeshException(
                500,
                "portfolio-person",
                "Не удалось определить профиль портфолио.",
            )
        }

        val personSegment = safePathSegment(personId)

        val eventsResult = runCatching {
            val root = call(
                "/portfolio/app/persons/$personSegment/events/list",
                mapOf("size" to "9999"),
            )
            parsePortfolioEvents(root.optJSONArray("data"))
        }

        val events = eventsResult.getOrDefault(emptyList())

        val rewardsResult = runCatching {
            val root = call(
                "/portfolio/app/persons/$personSegment/rewards/list",
                mapOf("size" to "9999"),
            )
            parsePortfolioRewards(root.optJSONArray("data"), events)
        }

        val diagnosticsResult = runCatching {
            val root = call(
                "/portfolio/app/persons/$personSegment/independent-diagnostic-grouped",
                mapOf("count" to "2"),
            )
            parseDiagnostics(root.optJSONArray("data"))
        }

        val rewards = rewardsResult.getOrDefault(emptyList())
        val diagnostics = diagnosticsResult.getOrDefault(emptyList())

        if (events.isEmpty() && rewards.isEmpty() && diagnostics.isEmpty()) {
            val error = eventsResult.exceptionOrNull()
                ?: rewardsResult.exceptionOrNull()
                ?: diagnosticsResult.exceptionOrNull()
            if (error != null) throw error
        }

        return PortfolioData(events = events, rewards = rewards, diagnostics = diagnostics)
    }

    private fun parsePortfolioEvents(array: JSONArray?): List<PortfolioEvent> {
        if (array == null) return emptyList()
        val result = mutableListOf<PortfolioEvent>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val name = JsonParse.string(item, "name")
            if (name.isBlank()) continue
            val id = JsonParse.string(item, "id")
            result += PortfolioEvent(
                id = id.ifBlank { name },
                name = name,
                result = portfolioScore(
                    JsonParse.string(item, "result"),
                    JsonParse.double(item, "maxScore"),
                ),
                date = JsonParse.date(JsonParse.string(item, "endDate", "startDate")),
                subject = dictionaryNames(item.optJSONArray("subjects")).ifBlank { null },
                stage = JsonParse.string(item, "stageEvent").ifBlank { null },
                level = dictionaryValue(item.optJSONObject("levelEvent")),
                status = dictionaryValue(item.optJSONObject("participationStatus")),
            )
        }
        return result.sortedByDescending { it.date }
    }

    private fun parsePortfolioRewards(
        array: JSONArray?,
        events: List<PortfolioEvent>,
    ): List<PortfolioReward> {
        if (array == null) return emptyList()
        val eventsById = events.associateBy { it.id }
        val result = mutableListOf<PortfolioReward>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val event = eventsById[JsonParse.string(item, "entityId")]
            val reward = JsonParse.string(item, "name")
                .ifBlank { dictionaryValue(item.optJSONObject("statusReward")).orEmpty() }
            val title = event?.name
                ?: JsonParse.string(item, "description").ifBlank { reward }
            if (title.isBlank()) continue
            val meta = buildList {
                event?.subject?.takeIf { it.isNotBlank() }?.let { add(it) }
                event?.stage?.takeIf { it.isNotBlank() }?.let { add(it) }
                dictionaryValue(item.optJSONObject("statusReward"))?.let { add(it) }
            }.distinct().joinToString(" · ")
            result += PortfolioReward(
                id = JsonParse.string(item, "id").ifBlank { "$title-$reward" },
                title = title,
                reward = reward.ifBlank { null },
                meta = meta.ifBlank { null },
                date = JsonParse.date(JsonParse.string(item, "date")),
            )
        }
        return result.sortedByDescending { it.date }
    }

    private fun parseDiagnostics(array: JSONArray?): List<Diagnostic> {
        if (array == null) return emptyList()
        val result = mutableListOf<Diagnostic>()
        for (y in 0 until array.length()) {
            val year = array.optJSONObject(y) ?: continue
            val yearTitle = JsonParse.string(year, "learningYear")
            val items = year.optJSONObject("diagnostics")?.optJSONArray("diagnostic") ?: continue
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val subject = JsonParse.string(item, "subject", "name")
                if (subject.isBlank()) continue
                val name = JsonParse.string(item, "name").takeIf {
                    it.isNotBlank() && it != subject
                }
                val date = JsonParse.date(JsonParse.string(item, "eventDate"))
                result += Diagnostic(
                    id = "$yearTitle-$subject-$date",
                    subject = subject,
                    name = name,
                    year = yearTitle.ifBlank { null },
                    date = date,
                    percent = JsonParse.double(item, "percentResult"),
                    level = diagnosticLevel(JsonParse.string(item, "levelType")),
                    mark = JsonParse.double(item, "markValue5")?.toInt()?.toString(),
                    note = JsonParse.string(item, "note").ifBlank { null },
                    url = JsonParse.string(item, "url").ifBlank { null },
                )
            }
        }
        return result.sortedWith(
            compareByDescending<Diagnostic> { it.date }.thenBy { it.subject }
        )
    }

    private fun diagnosticLevel(raw: String): String? = when (raw.uppercase()) {
        "BELOW_BASE", "BELOWBASE", "LOW" -> "Ниже базового"
        "BASE", "BASIC" -> "Базовый"
        "HIGH", "ADVANCED" -> "Повышенный"
        "OVER_HIGH", "OVERHIGH", "EXPERT" -> "Высокий"
        else -> raw.ifBlank { null }
    }

    private fun dictionaryValue(obj: JSONObject?): String? =
        obj?.let { JsonParse.string(it, "value", "name").ifBlank { null } }

    private fun dictionaryNames(array: JSONArray?): String {
        if (array == null) return ""
        val names = mutableListOf<String>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val value = JsonParse.string(item, "value", "name")
            if (value.isNotBlank()) names += value
        }
        return names.distinct().joinToString(", ")
    }

    private fun portfolioScore(result: String?, maxScore: Double?): String? {
        val raw = result?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val number = raw.replace(',', '.').toDoubleOrNull()
        if (number == null) return raw
        return if (maxScore != null && maxScore > 0.0) {
            "${formatNumber(number)} / ${formatNumber(maxScore)}"
        } else {
            formatNumber(number)
        }
    }

    private fun formatNumber(value: Double): String =
        if (value == value.toLong().toDouble()) {
            value.toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
        }

    // ------------------------------------------------------- вложения и ЦДЗ --

    suspend fun downloadAttachment(
        token: String,
        rawUrl: String,
        cookies: String = "",
    ): DownloadedFile = withContext(Dispatchers.IO) {
        val url = rawUrl.trim().toHttpUrlOrNull()
            ?: throw MeshException(400, "attachment-url", "У вложения нет корректной ссылки.")
        if (!url.isHttps) {
            throw MeshException(400, "attachment-scheme", "Вложение доступно только по HTTPS.")
        }
        val mosHost = isMosHost(url.host)
        val request = Request.Builder()
            .url(url)
            .header("Accept", "*/*")
            .header("Accept-Language", "ru-RU,ru;q=0.9")
            .header("User-Agent", userAgent())
            .apply {
                if (mosHost) {
                    header("Authorization", "Bearer $token")
                    header("Auth-Token", token)
                    header("X-Mes-Subsystem", "familyweb")
                    header("X-Mes-RoleId", "1")
                    header("Profile-Type", "student")
                    val cookie = filteredCookieHeader(cookies, token, mosHost = true)
                    if (cookie.isNotBlank()) header("Cookie", cookie)
                }
            }
            .get()
            .build()

        val startedAt = System.currentTimeMillis()
        DebugLog.d("FILE", "→ GET ${url.host}${url.encodedPath}")
        client.newCall(request).execute().use { response ->
            val elapsed = System.currentTimeMillis() - startedAt
            if (!response.isSuccessful) {
                DebugLog.w("FILE", "← ${response.code} ${url.host} · ${elapsed}мс")
                throw when (response.code) {
                    401, 403 -> MeshException(
                        response.code,
                        "attachment-auth",
                        "Нет доступа к вложению. Возможно, сессия МЭШ истекла.",
                    )

                    404 -> MeshException(404, "attachment-missing", "Вложение не найдено.")
                    else -> MeshException(
                        response.code,
                        "attachment-http",
                        "Не удалось скачать вложение (ошибка ${response.code}).",
                    )
                }
            }
            val body = response.body
                ?: throw MeshException(500, "attachment-empty", "Сервер вернул пустой файл.")
            val declared = body.contentLength()
            if (declared > maxAttachmentBytes) {
                throw MeshException(413, "attachment-large", "Вложение слишком большое.")
            }
            val output = java.io.ByteArrayOutputStream()
            body.byteStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxAttachmentBytes) {
                        throw MeshException(413, "attachment-large", "Вложение слишком большое.")
                    }
                    output.write(buffer, 0, read)
                }
            }
            val bytes = output.toByteArray()
            if (bytes.isEmpty()) {
                throw MeshException(500, "attachment-empty", "Файл вложения пустой.")
            }
            val mime = body.contentType()?.toString()?.substringBefore(';')?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: mimeFromUrl(url.toString())
                ?: "application/octet-stream"
            val name = url.pathSegments.lastOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let {
                    runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it)
                }
            DebugLog.i("FILE", "← ${response.code} ${bytes.size / 1024} КБ · ${elapsed}мс")
            DownloadedFile(bytes = bytes, mimeType = mime, fileName = name)
        }
    }

    /**
     * Одноразовая ссылка запуска цифрового материала.
     *
     * school.mos.ru отвечает либо `302` с `Location`, либо телом с URL.
     * Полученную ссылку нельзя запрашивать повторно: её открывает WebView.
     */
    suspend fun launchMaterial(
        token: String,
        studentId: Long,
        homeworkEntryId: Long,
        materialId: String,
        cookies: String = "",
    ): String = withContext(Dispatchers.IO) {
        if (homeworkEntryId <= 0 || materialId.isBlank()) {
            throw MeshException(400, "cdz-launch", "Не хватает данных для запуска ЦДЗ.")
        }
        val url = base.newBuilder()
            .addPathSegments("api/ej/partners/v1/homeworks/launch")
            .addQueryParameter("homework_entry_id", homeworkEntryId.toString())
            .addQueryParameter("material_id", materialId)
            .build()
        val cookie = filteredCookieHeader(cookies, token, mosHost = true)
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "ru-RU,ru;q=0.9")
            .header("User-Agent", userAgent())
            .header("Authorization", "Bearer $token")
            .header("Auth-Token", token)
            .header("X-Mes-Subsystem", "familyweb")
            .header("X-Mes-RoleId", "1")
            .header("Profile-Type", "student")
            .header("Profile-Id", studentId.toString())
            .apply { if (cookie.isNotBlank()) header("Cookie", cookie) }
            .get()
            .build()

        DebugLog.d("CDZ", "→ launch homework=$homeworkEntryId material=$materialId")
        val noRedirect = client.newBuilder().followRedirects(false).build()
        noRedirect.newCall(request).execute().use { response ->
            val location = response.header("Location")
            val text = response.body?.string().orEmpty()
            // МЭШ кладёт настоящую launcher-ссылку в тело ответа, а Location
            // может вести на общую страницу. Сначала ищем ссылку запуска.
            val link = extractLaunchLink(text, location)
            if (response.code == 401) {
                throw MeshException(401, "unauthorized", "Сессия истекла. Войдите заново.")
            }
            if (link.isNullOrBlank()) {
                DebugLog.w("CDZ", "← ${response.code} launch без ссылки")
                throw MeshException(
                    response.code.takeIf { it in 400..599 } ?: 502,
                    "cdz-launch",
                    if (response.code in 400..599) {
                        "МЭШ не выдал ссылку на ЦДЗ (ошибка ${response.code})."
                    } else {
                        "МЭШ не выдал ссылку на ЦДЗ. Попробуйте ещё раз."
                    },
                )
            }
            val parsed = link.trim().toHttpUrlOrNull()
                ?: throw MeshException(502, "cdz-launch", "МЭШ вернул некорректную ссылку.")
            if (!parsed.isHttps || !isMosHost(parsed.host)) {
                throw MeshException(502, "cdz-launch", "МЭШ вернул небезопасную ссылку.")
            }
            DebugLog.i(
                "CDZ",
                "← ${response.code} ссылка: ${parsed.host}${parsed.encodedPath} " +
                    "(${parsed.queryParameterNames.sorted().joinToString(",")})",
            )
            parsed.toString()
        }
    }

    /**
     * Статус попытки ЦДЗ из LRS.
     *
     * `work_id` — это `homework_entry_id`, `material_id` — `uuid` материала.
     * Веб-дневник не присылает профиль, поэтому пробуем несколько наборов
     * заголовков. Ошибки статуса не должны ломать список домашних заданий:
     * при любой неудаче возвращаем `null`.
     */
    suspend fun cdzResult(
        token: String,
        studentId: Long,
        personId: String,
        homeworkEntryId: Long,
        materialId: String,
        cookies: String = "",
    ): CdzResult? = withContext(Dispatchers.IO) {
        if (materialId.isBlank() || personId.isBlank() || homeworkEntryId <= 0) {
            return@withContext null
        }
        val context = JSONObject()
            .put("material_id", materialId)
            .put("person_id", personId)
            .put("work_type", "1")
            .put("work_id", homeworkEntryId)
            .toString()
        val url = base.newBuilder()
            .addPathSegments("api/lrs/v2/results")
            .addQueryParameter("context", context)
            .addQueryParameter("size", "20")
            .build()
        val cookie = filteredCookieHeader(cookies, token, mosHost = true)

        data class Variant(val profile: String?, val authToken: Boolean)
        val variants = listOf(
            Variant(null, true),
            Variant(personId, true),
            Variant(studentId.toString(), true),
            Variant(null, false),
            Variant(personId, false),
        )

        variants.forEachIndexed { index, variant ->
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json, text/plain, */*")
                .header("Accept-Language", "ru-RU,ru;q=0.9")
                .header("User-Agent", userAgent())
                .header("Authorization", "Bearer $token")
                .header("X-Mes-Subsystem", "familyweb")
                .header("X-Mes-RoleId", "1")
                .header("Profile-Type", "student")
                .apply {
                    if (variant.authToken) header("Auth-Token", token)
                    if (variant.profile != null) header("Profile-Id", variant.profile)
                    if (cookie.isNotBlank()) header("Cookie", cookie)
                }
                .get()
                .build()
            try {
                client.newCall(request).execute().use { response ->
                    val text = response.body?.string().orEmpty()
                    if (response.code in 200..299) {
                        val root = runCatching { JSONObject(text) }.getOrNull()
                        DebugLog.i("CDZ", "← ${response.code} LRS статус ${materialId.take(8)}")
                        return@withContext root?.let(::parseCdzResult)
                    }
                    if (response.code != 401 && response.code != 403) {
                        DebugLog.w("CDZ", "← ${response.code} LRS статус")
                        return@withContext null
                    }
                    DebugLog.w("CDZ", "← ${response.code} LRS вариант ${index + 1}")
                }
            } catch (error: Exception) {
                DebugLog.w("CDZ", "LRS статус: ${error.javaClass.simpleName}")
            }
        }
        null
    }

    private fun parseCdzResult(root: JSONObject): CdzResult {
        val content = JsonParse.array(root, "content")
        val attempts = (0 until content.length()).mapNotNull { content.optJSONObject(it) }
        if (attempts.isEmpty()) return CdzResult()
        val best = attempts.sortedWith(
            compareByDescending<JSONObject> { it.optBoolean("final") || it.optInt("status") == 2 }
                .thenByDescending { it.optString("started_at") },
        ).first()

        val items = JsonParse.array(best, "items")
        var sum = 0.0
        var max = 0.0
        var hasItemScores = false
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            JsonParse.double(item, "score")?.let { sum += it; hasItemScores = true }
            JsonParse.double(item, "max_score")?.let { max += it; hasItemScores = true }
        }
        val score = if (hasItemScores) sum else JsonParse.double(best, "score")
        val maxScore = if (hasItemScores) max else JsonParse.double(best, "max_score")
        val done = best.optBoolean("final") || best.optInt("status") == 2
        return CdzResult(
            started = true,
            done = done,
            score = score,
            maxScore = maxScore,
            mark = JsonParse.double(best, "recommended_mark")?.toInt(),
            attempts = attempts.size,
            durationSeconds = JsonParse.double(best, "duration")?.toInt(),
            startedAt = JsonParse.string(best, "started_at").ifBlank { null },
            resultUrl = JsonParse.string(best, "url_details").ifBlank { null },
        )
    }

    private fun extractHttpUrl(text: String): String? = extractHttpUrls(text).firstOrNull()

    private fun extractHttpUrls(text: String): List<String> {
        val normalized = text
            .replace("\\/", "/")
            .replace("&amp;", "&")
            .trim()
        val urls = Regex("https?://[^\\s\"'<>\\\\]+")
            .findAll(normalized)
            .map { it.value.trimEnd(')', ',', ';', '.') }
            .toList()
        if (normalized.startsWith("http://") || normalized.startsWith("https://")) {
            return listOf(normalized) + urls.filterNot { it == normalized }
        }
        return urls
    }

    /**
     * Ссылка запуска ЦДЗ из ответа `homeworks/launch`.
     *
     * Приоритет: launcher-ссылка school.mos.ru → страница uchebnik →
     * первый URL/заголовок Location. Иначе можно открыть общую страницу
     * МЭШ вместо задания и получить пустой экран.
     */
    private fun extractLaunchLink(text: String, location: String?): String? {
        val candidates = buildList {
            addAll(extractHttpUrls(text))
            location?.trim()?.takeIf { it.startsWith("https://") }?.let { add(it) }
        }
        return candidates.firstOrNull { it.contains("/api/launcher/v1/launch") }
            ?: candidates.firstOrNull { it.contains("uchebnik.mos.ru/exam/challenge/") }
            ?: candidates.firstOrNull()
    }

    private fun isMosHost(host: String): Boolean =
        host == "mos.ru" || host.endsWith(".mos.ru")

    private fun filteredCookieHeader(
        rawCookies: String,
        token: String,
        mosHost: Boolean,
    ): String {
        if (!mosHost) return ""
        val allowed = setOf(
            "aupd_token",
            "Ltpatoken2",
            // Session-Id-External / Session-Eom-Profile — сессия uchebnik.mos.ru,
            // на school.mos.ru её отправлять нельзя: launcher отвечает пусто.
            "JSESSIONID",
            "student_person_id",
            "user_login",
            "cluster",
            "aupd_current_role",
            "obr_id",
            "auth_flag",
            "subsystem_id",
        )
        val result = linkedMapOf<String, String>()
        rawCookies.split(';').forEach { part ->
            val name = part.substringBefore('=', "").trim()
            val value = part.substringAfter('=', "").trim()
            if (name in allowed && value.isNotBlank()) result[name] = value
        }
        if (result["aupd_token"].isNullOrBlank() && token.isNotBlank()) {
            result["aupd_token"] = token
        }
        return result.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    private val maxAttachmentBytes = 50L * 1024 * 1024

    private fun flexibleId(value: Any?): String = when (value) {
        null -> ""
        is String -> value.trim()
        is Number -> if (value.toDouble() == Math.floor(value.toDouble())) {
            value.toLong().toString()
        } else {
            value.toString()
        }

        is JSONObject -> flexibleId(value.opt("value")).ifBlank { flexibleId(value.opt("id")) }
        else -> ""
    }

    private fun safePathSegment(raw: String): String =
        raw.trim().filter { it.isLetterOrDigit() || it == '-' || it == '_' }

    private val richTextKeys = listOf(
        "text", "content", "title", "description", "body", "label", "caption",
        "paragraph", "items", "children", "blocks", "data", "value",
    )

    private fun plainDescription(raw: String?): String {
        val source = raw?.trim().orEmpty()
        if (source.isEmpty()) return ""
        val parsed = runCatching { JSONTokener(source).nextValue() }.getOrNull()
        val extracted = when (parsed) {
            null -> ""
            is String -> parsed
            is JSONObject, is JSONArray -> collectRichText(parsed, 0)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .joinToString("\n")

            else -> ""
        }
        return stripHtml(extracted.ifBlank { source })
    }

    private fun collectRichText(value: Any?, depth: Int): List<String> {
        if (value == null || depth > 24) return emptyList()
        return when (value) {
            is String -> listOf(value)
            is JSONArray -> (0 until value.length()).flatMap {
                collectRichText(value.opt(it), depth + 1)
            }

            is JSONObject -> richTextKeys.flatMap { key ->
                if (value.has(key) && !value.isNull(key)) {
                    collectRichText(value.opt(key), depth + 1)
                } else {
                    emptyList()
                }
            }

            else -> emptyList()
        }
    }

    private fun stripHtml(raw: String): String {
        if (raw.isBlank()) return ""
        val text = raw
            .replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</p\\s*>"), "\n")
            .replace(Regex("(?s)<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&laquo;", "«")
            .replace("&raquo;", "»")
            .replace(Regex("&#(\\d+);")) { match ->
                match.groupValues[1].toIntOrNull()?.toChar()?.toString().orEmpty()
            }
            .replace(Regex("&#x([0-9a-fA-F]+);")) { match ->
                match.groupValues[1].toIntOrNull(16)?.toChar()?.toString().orEmpty()
            }
        return text
            .replace(Regex("[\\t\\u00A0 ]+"), " ")
            .split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    // ---------------------------------------------------------------- transport --

    private fun execute(
        path: String,
        token: String,
        method: String = "GET",
        params: Map<String, String> = emptyMap(),
        body: String? = null,
        profileId: Long? = null,
        subsystem: String = "familyweb",
        cookie: String? = null,
        referer: String? = null,
        familyHeaders: Boolean = true,
        extraHeaders: Map<String, String> = emptyMap(),
    ): String {
        val url = base.newBuilder()
            .addPathSegments(path.trimStart('/'))
            .apply { params.forEach { (key, value) -> addQueryParameter(key, value) } }
            .build()

        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "ru-RU,ru;q=0.9")
            .header("User-Agent", userAgent())
            .header("Authorization", "Bearer $token")
            .header("X-Mes-Subsystem", subsystem)

        if (familyHeaders) {
            builder.header("Auth-Token", token)
                .header("X-Mes-RoleId", "1")
                .header("Profile-Type", "student")
            if (profileId != null) builder.header("Profile-Id", profileId.toString())
        }
        if (cookie != null) builder.header("Cookie", cookie)
        if (referer != null) builder.header("Referer", referer)
        extraHeaders.forEach { (key, value) -> builder.header(key, value) }

        val request = builder.apply {
            when (method) {
                "POST" -> post((body ?: "").toRequestBody(JSON))
                "DELETE" -> delete()
                else -> get()
            }
        }.build()

        val startedAt = System.currentTimeMillis()
        DebugLog.d("HTTP", "→ $method ${url.encodedPath}")
        try {
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                val elapsed = System.currentTimeMillis() - startedAt
                if (!response.isSuccessful) {
                    DebugLog.w("HTTP", "← ${response.code} $method ${url.encodedPath} · ${elapsed}мс")
                    throw when (response.code) {
                        401 -> MeshException(401, "unauthorized", "Сессия истекла. Войдите заново.")
                        403 -> MeshException(403, "forbidden", "Нет доступа к данным этого профиля.")
                        404 -> MeshException(404, "not-found", "Данные не найдены.")
                        else -> MeshException(
                            response.code,
                            "http-${response.code}",
                            "Сервер МЭШ ответил ошибкой ${response.code}.",
                        )
                    }
                }
                DebugLog.d("HTTP", "← ${response.code} $method ${url.encodedPath} · ${elapsed}мс")
                return text
            }
        } catch (error: MeshException) {
            throw error
        } catch (error: Throwable) {
            DebugLog.e("HTTP", "✖ $method ${url.encodedPath}", error)
            throw error
        }
    }

    private fun userAgent(): String =
        "Mozilla/5.0 (Linux; Android ${Build.VERSION.RELEASE}; K) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

    // ------------------------------------------------------------------ parsing --

    fun parseProfile(root: JSONObject): Profile {
        val children = mutableListOf<Child>()
        val array = JsonParse.array(root, "children", "students", "payload")
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            children += parseChild(item)
        }
        if (children.isEmpty()) {
            root.optJSONObject("profile")?.let { profile ->
                if (profile.has("class_name") || profile.has("class_unit_id")) {
                    children += parseChild(profile)
                }
            }
        }

        val representative = array.optJSONObject(0)
            ?.optJSONArray("representatives")
            ?.optJSONObject(0)
        val parentName = JsonParse.personName(representative)
            .ifBlank { JsonParse.string(root, "parent_name") }
            .ifBlank { "Родитель" }

        return Profile(parentName = parentName, children = children)
    }

    private fun parseChild(json: JSONObject): Child {
        val id = JsonParse.double(json, "id", "student_id", "user_id")?.toLong() ?: 0L
        val personId = JsonParse.string(json, "contingent_guid", "person_id", "personId")
        val last = JsonParse.string(json, "last_name")
        val first = JsonParse.string(json, "first_name")
        val middle = JsonParse.string(json, "middle_name")
        val name = listOf(last, first, middle)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { JsonParse.string(json, "name").ifBlank { "Ученик" } }
        val school = json.optJSONObject("school")
        val className = JsonParse.string(json, "class_name")
            .ifBlank { json.optJSONObject("class_unit")?.optString("name").orEmpty() }
        val schoolName = JsonParse.string(json, "school_name")
            .ifBlank { school?.optString("short_name").orEmpty() }
            .ifBlank { school?.optString("name").orEmpty() }

        return Child(
            id = id,
            personId = personId,
            name = name,
            firstName = first.ifBlank { name },
            className = className,
            schoolName = schoolName,
        )
    }

    fun parseSchedule(root: JSONObject, date: LocalDate): List<Lesson> {
        val array = JsonParse.array(root, "activities", "lessons", "payload", "data")
        val lessons = mutableListOf<Lesson>()
        var number = 0
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val type = JsonParse.string(item, "type", "lesson_education_type").uppercase()
            if (type == "BREAK") continue

            val lesson = item.optJSONObject("lesson")
            val subject = JsonParse.string(item, "subject_name")
                .ifBlank { lesson?.optString("subject_name").orEmpty() }
                .ifBlank { lesson?.optJSONObject("subject")?.optString("name").orEmpty() }
                .ifBlank { "Урок" }

            val begin = JsonParse.time(JsonParse.string(item, "begin_time"))
                ?: JsonParse.time(JsonParse.string(item, "time"))
            val end = JsonParse.time(JsonParse.string(item, "end_time"))
            val room = JsonParse.string(item, "room_number", "room_name")
                .ifBlank { lesson?.optString("room_number").orEmpty() }
                .ifBlank { lesson?.optString("room_name").orEmpty() }
            val teacher = JsonParse.teacher(item.optJSONObject("teacher"))
                ?: JsonParse.teacher(lesson?.optJSONObject("teacher"))
            val topic = item.optJSONObject("details")?.optString("lesson_topic").orEmpty()
                .ifBlank { lesson?.optJSONObject("details")?.optString("lesson_topic").orEmpty() }

            val marks = mutableListOf<String>()
            collectMarkValues(item.optJSONArray("marks"), marks)
            collectMarkValues(lesson?.optJSONArray("marks"), marks)
            collectMarkValues(item.optJSONArray("evaluation"), marks)

            val homework = StringBuilder()
            appendHomeworks(item.optJSONArray("lesson_homeworks"), homework)
            appendHomeworks(lesson?.optJSONArray("lesson_homeworks"), homework)
            val homeworkText = homework.toString()
                .takeIf { it.isNotBlank() }
                ?: JsonParse.string(item, "homework").ifBlank { null }

            number += 1
            val explicitNumber = item.optInt("number", 0)
            val scheduleItemId = sequenceOf(
                lesson?.opt("schedule_item_id"),
                item.opt("schedule_item_id"),
                lesson?.opt("lesson_schedule_item_id"),
                item.opt("lesson_schedule_item_id"),
                lesson?.opt("lesson_id"),
                item.opt("lesson_id"),
                lesson?.opt("id"),
                item.opt("id"),
            ).firstNotNullOfOrNull { positiveLong(it) }
            lessons += Lesson(
                id = JsonParse.string(item, "id").ifBlank { "$date-$number" },
                scheduleItemId = scheduleItemId,
                number = if (explicitNumber > 0) explicitNumber else number,
                subject = subject,
                begin = begin,
                end = end,
                room = room.ifBlank { null },
                teacher = teacher,
                topic = topic.ifBlank { null },
                marks = marks.distinct(),
                homework = homeworkText,
                isControl = type.contains("CONTROL") ||
                    type.contains("TEST") ||
                    item.opt("control") != null,
                isMissed = JsonParse.bool(item, "is_missed_lesson"),
            )
        }
        return lessons.sortedBy { it.begin ?: java.time.LocalTime.MAX }
    }

    private fun collectMarkValues(array: JSONArray?, target: MutableList<String>) {
        if (array == null) return
        for (i in 0 until array.length()) {
            when (val value = array.opt(i)) {
                is JSONObject -> JsonParse.markValue(value)?.let { target += it }
                is Number -> target += if (value.toDouble() == Math.floor(value.toDouble())) {
                    value.toLong().toString()
                } else {
                    value.toString()
                }
                is String -> if (value.isNotBlank()) target += value.trim()
            }
        }
    }

    private fun appendHomeworks(array: JSONArray?, builder: StringBuilder) {
        if (array == null) return
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val text = JsonParse.string(item, "description", "text", "homework")
            if (text.isBlank()) continue
            if (builder.isNotEmpty()) builder.append("\n")
            builder.append(text)
        }
    }

    fun parseHomeworks(root: JSONObject): List<Homework> {
        val array = JsonParse.array(root, "payload", "homeworks", "data", "items")
        val result = mutableListOf<Homework>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val description = JsonParse.string(item, "description", "homework", "text")
            val materials = mutableListOf<String>()
            val attachments = mutableListOf<HomeworkAttachment>()
            val cdzMaterials = mutableListOf<CdzMaterial>()
            val materialArray = JsonParse.array(item, "materials")
            for (m in 0 until materialArray.length()) {
                val material = materialArray.optJSONObject(m) ?: continue
                val title = JsonParse.string(material, "title", "name")
                    .ifBlank { "Материал" }
                val type = JsonParse.string(material, "type")
                val lowerType = type.lowercase(Locale.US)
                val isCdz = isCdzMaterial(material)
                val isAttachment = lowerType in attachmentTypes
                if (title.isNotBlank() && !isCdz && !isAttachment) materials += title
                val urls = collectMaterialUrls(material)

                if (isCdz) {
                    cdzMaterials += CdzMaterial(
                        id = JsonParse.string(material, "uuid", "id")
                            .ifBlank { title },
                        uuid = JsonParse.string(material, "uuid"),
                        title = title,
                        type = type,
                        typeName = cdzTypeLabel(type)
                            .ifBlank { JsonParse.string(material, "type_name").ifBlank { null } },
                        partner = material.optJSONObject("partner")
                            ?.optString("name")
                            ?.ifBlank { null }
                            ?: material.optJSONObject("publishing_house")
                                ?.optString("name")
                                ?.ifBlank { null },
                        description = JsonParse.string(material, "description").ifBlank { null },
                    )
                }

                if (isAttachment) {
                    if (urls.isEmpty()) {
                        attachments += HomeworkAttachment(name = title, url = "")
                    } else {
                        urls.forEachIndexed { index, url ->
                            attachments += HomeworkAttachment(
                                name = if (urls.size > 1) "$title ${index + 1}" else title,
                                url = url,
                                mimeType = mimeFromUrl(url),
                            )
                        }
                    }
                }
            }

            val rawAttachments = JsonParse.array(item, "attachments")
            for (a in 0 until rawAttachments.length()) {
                val attachment = rawAttachments.optJSONObject(a) ?: continue
                val name = JsonParse.string(attachment, "name", "file_name", "title")
                    .ifBlank { "Вложение" }
                val url = absoluteMosUrl(
                    JsonParse.string(attachment, "url", "link", "href")
                        .ifBlank {
                            attachment.optJSONObject("url")?.optString("url").orEmpty()
                        }
                ) ?: continue
                attachments += HomeworkAttachment(
                    name = name,
                    url = url,
                    mimeType = JsonParse.string(attachment, "mime_type", "content_type")
                        .ifBlank { mimeFromUrl(url) },
                )
            }

            if (description.isBlank() && materials.isEmpty() &&
                attachments.isEmpty() && cdzMaterials.isEmpty()
            ) {
                continue
            }

            val date = JsonParse.date(JsonParse.string(item, "date"))
                ?: JsonParse.date(JsonParse.string(item, "date_assigned_on"))
                ?: LocalDate.now()

            result += Homework(
                id = JsonParse.string(item, "id", "homework_entry_student_id")
                    .ifBlank { "$date-${result.size}" },
                entryStudentId = JsonParse.double(
                    item,
                    "homework_entry_student_id",
                    "id",
                )?.toLong() ?: -1L,
                subject = JsonParse.string(item, "subject_name").ifBlank { "Домашнее задание" },
                subjectId = JsonParse.double(item, "subject_id")?.toLong() ?: -1L,
                description = description,
                date = date,
                assignedOn = JsonParse.date(JsonParse.string(item, "date_assigned_on")),
                isDone = JsonParse.bool(item, "is_done", "isDone", "done"),
                type = JsonParse.string(item, "type").ifBlank { "LESSON" },
                materials = materials.distinct(),
                attachments = attachments.distinctBy { it.url to it.name },
                cdzMaterials = cdzMaterials.distinctBy { it.uuid.ifBlank { it.id } },
                homeworkEntryId = JsonParse.double(
                    item,
                    "homework_entry_id",
                    "homeworkEntryId",
                )?.toLong() ?: -1L,
            )
        }
        return result.sortedWith(compareBy<Homework> { it.date }.thenBy { it.subject })
    }

    private val attachmentTypes = setOf("attachment", "attachments", "file", "files")

    private fun isCdzMaterial(material: JSONObject): Boolean {
        val type = JsonParse.string(material, "type").lowercase(Locale.US)
        if (type in attachmentTypes) return false
        if (JsonParse.string(material, "uuid").isBlank()) return false
        return type in setOf("fizikon_module", "test_task_binding", "test_spec_binding") ||
            JsonParse.string(material, "selected_mode").equals("execute", ignoreCase = true) ||
            JsonParse.double(material, "action_id")?.toInt() == 1
    }

    private fun cdzTypeLabel(type: String): String = when (type.lowercase(Locale.US)) {
        "fizikon_module" -> "Самостоятельная работа"
        "test_task_binding" -> "Задание"
        "test_spec_binding" -> "Тематический тест"
        else -> ""
    }

    private fun collectMaterialUrls(value: Any?, depth: Int = 0): List<String> {
        if (value == null || value == JSONObject.NULL || depth > 5) return emptyList()
        val out = linkedSetOf<String>()
        fun walk(node: Any?, level: Int) {
            if (node == null || node == JSONObject.NULL || level > 5) return
            when (node) {
                is String -> absoluteMosUrl(node)?.let(out::add)
                is JSONArray -> for (i in 0 until node.length()) walk(node.opt(i), level + 1)
                is JSONObject -> {
                    urlKeys.forEach { key ->
                        if (node.has(key) && !node.isNull(key)) walk(node.opt(key), level + 1)
                    }
                    urlContainers.forEach { key ->
                        if (node.has(key) && !node.isNull(key)) walk(node.opt(key), level + 1)
                    }
                }
            }
        }
        walk(value, depth)
        return out.toList()
    }

    private val urlKeys = listOf(
        "url", "link", "href", "address", "web_url", "webUrl",
        "action_url", "actionUrl", "target_url", "targetUrl",
        "resource_url", "resourceUrl", "file_url", "fileUrl",
    )
    private val urlContainers = listOf("urls", "action", "target", "resource", "file")

    private fun absoluteMosUrl(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (text.isBlank() || text == "null") return null
        if (text.startsWith("//")) return "https:$text"
        if (text.startsWith("/")) return "https://school.mos.ru$text"
        val url = text.toHttpUrlOrNull() ?: return null
        if (url.scheme != "https" && url.scheme != "http") return null
        if (url.host != "mos.ru" && !url.host.endsWith(".mos.ru")) return null
        return url.toString()
    }

    private fun mimeFromUrl(url: String): String? {
        val path = url.toHttpUrlOrNull()?.encodedPath?.lowercase().orEmpty()
        return when {
            path.endsWith(".png") -> "image/png"
            path.endsWith(".jpg") || path.endsWith(".jpeg") -> "image/jpeg"
            path.endsWith(".webp") -> "image/webp"
            path.endsWith(".gif") -> "image/gif"
            path.endsWith(".pdf") -> "application/pdf"
            path.endsWith(".txt") -> "text/plain"
            path.endsWith(".doc") -> "application/msword"
            path.endsWith(".docx") ->
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            else -> null
        }
    }

    fun parseMarks(root: JSONObject): List<Mark> {
        val array = JsonParse.array(root, "payload", "marks", "data", "items")
        val result = mutableListOf<Mark>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            parseMark(item)?.let { result += it }
        }
        return result.sortedByDescending { it.date }
    }

    private fun parseMark(item: JSONObject, fallbackSubject: String = ""): Mark? {
        val value = JsonParse.markValue(item) ?: return null
        if (value.isBlank()) return null
        val subject = JsonParse.string(item, "subject_name").ifBlank { fallbackSubject }
        val date = JsonParse.date(JsonParse.string(item, "date"))
            ?: JsonParse.date(JsonParse.string(item, "created_at"))
            ?: LocalDate.now()

        return Mark(
            id = JsonParse.string(item, "id").ifBlank { "$subject-$date-$value" },
            value = value,
            subject = subject.ifBlank { "Оценка" },
            subjectId = JsonParse.string(item, "subject_id"),
            date = date,
            controlForm = JsonParse.string(item, "control_form_name").ifBlank { null },
            weight = JsonParse.double(item, "weight") ?: 1.0,
            comment = JsonParse.string(item, "comment").ifBlank { null },
            isExam = JsonParse.bool(item, "is_exam"),
        )
    }

    fun parseSubjectMarks(raw: String): List<SubjectSummary> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        val token = JSONTokener(trimmed).nextValue()
        val array = when (token) {
            is JSONArray -> token
            is JSONObject -> JsonParse.array(token, "payload", "subjects", "data", "items")
            else -> JSONArray()
        }

        val result = mutableListOf<SubjectSummary>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val subjectName = JsonParse.string(item, "subject_name", "name")
            val subjectId = JsonParse.string(item, "subject_id", "id")
            val periods = mutableListOf<PeriodMark>()
            val allMarks = mutableListOf<Mark>()

            val periodArray = JsonParse.array(item, "periods")
            val periodObjects = mutableListOf<JSONObject>()
            if (periodArray.length() > 0) {
                for (p in 0 until periodArray.length()) {
                    periodArray.optJSONObject(p)?.let { periodObjects += it }
                }
            } else {
                item.optJSONObject("periods")?.let { objectPeriods ->
                    for (key in objectPeriods.keys()) {
                        objectPeriods.optJSONObject(key)?.let { periodObjects += it }
                    }
                }
            }

            for (period in periodObjects) {
                val periodMarks = mutableListOf<Mark>()
                val marksArray = JsonParse.array(period, "marks", "values")
                for (m in 0 until marksArray.length()) {
                    val markJson = marksArray.optJSONObject(m) ?: continue
                    parseMark(markJson, subjectName)?.let {
                        periodMarks += it
                        allMarks += it
                    }
                }
                periods += PeriodMark(
                    title = JsonParse.string(period, "title", "name").ifBlank { "Период" },
                    value = JsonParse.string(period, "value", "fixed_value", "final_mark")
                        .ifBlank { null },
                    marks = periodMarks.sortedByDescending { it.date },
                )
            }

            if (allMarks.isEmpty()) {
                val topMarks = JsonParse.array(item, "marks", "values")
                for (m in 0 until topMarks.length()) {
                    val markJson = topMarks.optJSONObject(m) ?: continue
                    parseMark(markJson, subjectName)?.let { allMarks += it }
                }
            }

            if (subjectName.isBlank() && allMarks.isEmpty()) continue
            result += SubjectSummary(
                id = subjectId.ifBlank { subjectName },
                name = subjectName.ifBlank { "Предмет" },
                average = JsonParse.double(item, "average", "average_mark"),
                yearMark = JsonParse.string(item, "year_mark", "final_mark", "yearMark")
                    .ifBlank { null },
                periods = periods,
                marks = allMarks.sortedByDescending { it.date },
            )
        }
        return result.sortedBy { it.name }
    }

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
