package ru.mesh.minimal.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import ru.mesh.minimal.data.AppPreferences
import ru.mesh.minimal.data.Child
import ru.mesh.minimal.data.CdzMaterial
import ru.mesh.minimal.data.CdzResult
import ru.mesh.minimal.data.DemoData
import ru.mesh.minimal.data.DemoRepository
import ru.mesh.minimal.data.DiaryDay
import ru.mesh.minimal.data.Homework
import ru.mesh.minimal.data.HomeworkAttachment
import ru.mesh.minimal.data.Lesson
import ru.mesh.minimal.data.LessonPhotoFile
import ru.mesh.minimal.data.LlmClient
import ru.mesh.minimal.data.LlmSettings
import ru.mesh.minimal.data.Mark
import ru.mesh.minimal.data.MeshApi
import ru.mesh.minimal.data.MeshRepository
import ru.mesh.minimal.data.Olympiad
import ru.mesh.minimal.data.OlympiadDetails
import ru.mesh.minimal.data.PortfolioData
import ru.mesh.minimal.data.Profile
import ru.mesh.minimal.data.RemoteRepository
import ru.mesh.minimal.data.Session
import ru.mesh.minimal.data.SessionStore
import ru.mesh.minimal.data.SubjectSummary
import ru.mesh.minimal.data.ThemeMode
import ru.mesh.minimal.data.WebCookies
import ru.mesh.minimal.data.WeekSchedule
import ru.mesh.minimal.log.DebugLog
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.LocalDate

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val store = SessionStore(app)
    private val preferences = AppPreferences(app)
    private val api = MeshApi()

    private var repository: MeshRepository? = null
    private var sessionValue: Session? = null

    private val _appState = MutableStateFlow<AppState>(AppState.Booting)
    val appState: StateFlow<AppState> = _appState.asStateFlow()

    private val _loginBusy = MutableStateFlow(false)
    val loginBusy: StateFlow<Boolean> = _loginBusy.asStateFlow()

    private val _themeMode = MutableStateFlow(ThemeMode.Dark)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    private val _selectedDate = MutableStateFlow(LocalDate.now())
    val selectedDate: StateFlow<LocalDate> = _selectedDate.asStateFlow()

    private val _scheduleWeekStart = MutableStateFlow(DateText.mondayOf(LocalDate.now()))
    val scheduleWeekStart: StateFlow<LocalDate> = _scheduleWeekStart.asStateFlow()

    private val _homeworkWeekStart = MutableStateFlow(DateText.mondayOf(LocalDate.now()))
    val homeworkWeekStart: StateFlow<LocalDate> = _homeworkWeekStart.asStateFlow()

    private val _diaryState = MutableStateFlow<UiState<DiaryDay>>(UiState.Loading)
    val diaryState: StateFlow<UiState<DiaryDay>> = _diaryState.asStateFlow()

    private val _weekState = MutableStateFlow<UiState<WeekSchedule>>(UiState.Loading)
    val weekState: StateFlow<UiState<WeekSchedule>> = _weekState.asStateFlow()

    private val _homeworkState = MutableStateFlow<UiState<List<Homework>>>(UiState.Loading)
    val homeworkState: StateFlow<UiState<List<Homework>>> = _homeworkState.asStateFlow()

    private val _marksState = MutableStateFlow<UiState<MarksData>>(UiState.Loading)
    val marksState: StateFlow<UiState<MarksData>> = _marksState.asStateFlow()

    private val _olympiadsState = MutableStateFlow<UiState<List<Olympiad>>>(UiState.Loading)
    val olympiadsState: StateFlow<UiState<List<Olympiad>>> = _olympiadsState.asStateFlow()

    private val _olympiadScopeMine = MutableStateFlow(true)
    val olympiadScopeMine: StateFlow<Boolean> = _olympiadScopeMine.asStateFlow()

    private val _olympiadDetail = MutableStateFlow<UiState<OlympiadDetails>?>(null)
    val olympiadDetail: StateFlow<UiState<OlympiadDetails>?> = _olympiadDetail.asStateFlow()

    private val _portfolioState = MutableStateFlow<UiState<PortfolioData>>(UiState.Loading)
    val portfolioState: StateFlow<UiState<PortfolioData>> = _portfolioState.asStateFlow()

    private val _lessonPhotoState = MutableStateFlow(LessonPhotoState())
    val lessonPhotoState: StateFlow<LessonPhotoState> = _lessonPhotoState.asStateFlow()

    private val _attachmentView = MutableStateFlow<AttachmentViewState>(AttachmentViewState.Idle)
    val attachmentView: StateFlow<AttachmentViewState> = _attachmentView.asStateFlow()

    private val _cdzView = MutableStateFlow<CdzViewState>(CdzViewState.Idle)
    val cdzView: StateFlow<CdzViewState> = _cdzView.asStateFlow()

    /** Полная cookie-сессия сайта нужна для запуска ЦДЗ; одного токена мало. */
    private val _cdzSessionFull = MutableStateFlow(false)
    val cdzSessionFull: StateFlow<Boolean> = _cdzSessionFull.asStateFlow()

    /** Запрос на видимый WebView-вход из ЦДЗ (например, при пустой странице). */
    private val _webLoginRequest = MutableStateFlow(false)
    val webLoginRequest: StateFlow<Boolean> = _webLoginRequest.asStateFlow()

    private var lastCdzRequest: Pair<Homework, CdzMaterial>? = null

    private val _cdzResults = MutableStateFlow<Map<String, CdzResult>>(emptyMap())
    val cdzResults: StateFlow<Map<String, CdzResult>> = _cdzResults.asStateFlow()

    private val _llmState = MutableStateFlow<LlmState>(LlmState.Idle)
    val llmState: StateFlow<LlmState> = _llmState.asStateFlow()

    private val _llmSettings = MutableStateFlow(LlmSettings())
    val llmSettings: StateFlow<LlmSettings> = _llmSettings.asStateFlow()

    private var diaryJob: Job? = null
    private var weekJob: Job? = null
    private var homeworkJob: Job? = null
    private var marksJob: Job? = null
    private var olympiadsJob: Job? = null
    private var olympiadDetailJob: Job? = null
    private var portfolioJob: Job? = null
    private var photoJob: Job? = null
    private var attachmentJob: Job? = null
    private var cdzJob: Job? = null
    private var cdzResultsJob: Job? = null
    private var cdzContext: Pair<Long, String>? = null
    private var llmJob: Job? = null

    private val llm = LlmClient()

    private data class CacheEntry<T>(val value: T, val at: Long)

    private val scheduleCache = mutableMapOf<LocalDate, CacheEntry<List<Lesson>>>()
    private val diaryCache = mutableMapOf<LocalDate, CacheEntry<DiaryDay>>()
    private val homeworkCache = mutableMapOf<Pair<LocalDate, LocalDate>, CacheEntry<List<Homework>>>()
    private var marksCache: CacheEntry<MarksData>? = null
    private val olympiadsCache = mutableMapOf<Boolean, CacheEntry<List<Olympiad>>>()
    private var portfolioCache: CacheEntry<PortfolioData>? = null
    private val cdzResultCache = mutableMapOf<String, CacheEntry<CdzResult?>>()
    private var lastOlympiad: Olympiad? = null

    private val cacheTtl = 90_000L

    private val maxLessonPhotoBytes = 25L * 1024 * 1024

    init {
        viewModelScope.launch {
            preferences.themeMode.collect { _themeMode.value = it }
        }
        viewModelScope.launch {
            preferences.llmSettings.collect { _llmSettings.value = it }
        }
        viewModelScope.launch { restoreSession() }
    }

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        viewModelScope.launch { preferences.setThemeMode(mode) }
    }

    fun showMessage(text: String) {
        _messages.tryEmit(text)
    }

    // ------------------------------------------------------------------ сессия --

    private suspend fun restoreSession() {
        val stored = store.read()
        when {
            stored.isDemo -> {
                DebugLog.i("AUTH", "Восстановлена демо-сессия")
                val session = Session(
                    token = "",
                    isDemo = true,
                    parentName = DemoData.profile.parentName,
                    children = DemoData.profile.children,
                    selectedChildId = DemoData.profile.children.first().id,
                )
                activate(session, DemoRepository())
            }

            stored.token.isNotBlank() -> {
                if (stored.children.isNotEmpty()) {
                    DebugLog.i("AUTH", "Восстановлена сессия МЭШ")
                    val child = stored.children.firstOrNull { it.id == stored.selectedChildId }
                        ?: stored.children.first()
                    val session = Session(
                        token = stored.token,
                        isDemo = false,
                        parentName = stored.parentName,
                        children = stored.children,
                        selectedChildId = child.id,
                        cookiesSchool = stored.cookiesSchool,
                        cookiesUchebnik = stored.cookiesUchebnik,
                    )
                    activate(
                        session,
                        RemoteRepository(
                            api,
                            stored.token,
                            child.id,
                            child.personId,
                            cookies = stored.cookiesSchool,
                        ),
                    )
                    refreshProfile(silent = true)
                } else {
                    authenticate(stored.token, stored.cookiesSchool, stored.cookiesUchebnik)
                }
            }

            else -> _appState.value = AppState.Login()
        }
    }

    fun signIn(token: String) {
        val clean = token.trim()
        if (clean.length < 20 || clean.contains(' ')) {
            _appState.value = AppState.Login("Это не похоже на токен МЭШ. Скопируйте строку целиком.")
            return
        }
        authenticate(clean, "aupd_token=$clean", "")
    }

    /** Вызывается после входа в WebView: токен и cookie уже лежат в CookieManager. */
    fun signInFromWeb(schoolCookies: String, uchebnikCookies: String): Boolean {
        val token = WebCookies.tokenFrom(schoolCookies)
            ?: WebCookies.tokenFrom(uchebnikCookies)
            ?: return false
        WebCookies.install(schoolCookies, uchebnikCookies, token)
        authenticate(token, schoolCookies, uchebnikCookies)
        return true
    }

    private fun authenticate(
        token: String,
        cookiesSchool: String = "",
        cookiesUchebnik: String = "",
    ) {
        viewModelScope.launch {
            _loginBusy.value = true
            DebugLog.i("AUTH", "Вход по токену МЭШ")
            try {
                val profile = api.profile(token)
                if (profile.children.isEmpty()) {
                    DebugLog.w("AUTH", "В профиле нет учеников")
                    _appState.value = AppState.Login("В профиле не найден ни один ученик.")
                    return@launch
                }
                DebugLog.i("AUTH", "Вход выполнен: учеников ${profile.children.size}")
                val child = profile.children.first()
                val school = cookiesSchool.ifBlank { "aupd_token=$token" }
                val session = Session(
                    token = token,
                    isDemo = false,
                    parentName = profile.parentName,
                    children = profile.children,
                    selectedChildId = child.id,
                    cookiesSchool = school,
                    cookiesUchebnik = cookiesUchebnik,
                )
                store.save(
                    token,
                    false,
                    profile.parentName,
                    profile.children,
                    child.id,
                    cookiesSchool = school,
                    cookiesUchebnik = cookiesUchebnik,
                )
                activate(
                    session,
                    RemoteRepository(api, token, child.id, child.personId, cookies = school),
                )
            } catch (error: Exception) {
                DebugLog.e("AUTH", "Ошибка входа", error)
                _appState.value = AppState.Login(describe(error))
            } finally {
                _loginBusy.value = false
            }
        }
    }

    fun enterDemo() {
        viewModelScope.launch {
            DebugLog.i("AUTH", "Включён демо-режим")
            val profile = DemoData.profile
            val child = profile.children.first()
            store.save("", true, profile.parentName, profile.children, child.id)
            activate(
                Session("", true, profile.parentName, profile.children, child.id),
                DemoRepository(),
            )
        }
    }

    fun signOut() {
        viewModelScope.launch {
            DebugLog.i("AUTH", "Выход из аккаунта")
            store.clear()
            WebCookies.clear()
            repository = null
            sessionValue = null
            clearCaches()
            _cdzSessionFull.value = false
            _appState.value = AppState.Login()
        }
    }

    fun selectChild(id: Long) {
        val current = sessionValue ?: return
        val child = current.children.firstOrNull { it.id == id } ?: return
        if (child.id == current.selectedChildId) return
        val updated = current.copy(selectedChildId = child.id)
        sessionValue = updated
        _appState.value = AppState.Ready(updated)
        DebugLog.i("AUTH", "Выбран ребёнок: ${child.name}")
        val token = updated.token
        repository = if (updated.isDemo) {
            DemoRepository()
        } else {
            RemoteRepository(
                api,
                token,
                child.id,
                child.personId,
                cookies = updated.cookiesSchool,
            )
        }
        viewModelScope.launch { store.selectChild(child.id) }
        clearCaches()
        reloadAll()
    }

    fun refreshProfile(silent: Boolean = false) {
        val current = sessionValue ?: return
        if (current.isDemo) return
        viewModelScope.launch {
            try {
                val profile = api.profile(current.token)
                if (profile.children.isEmpty()) return@launch
                val selected = profile.children.firstOrNull { it.id == current.selectedChildId }
                    ?: profile.children.first()
                val updated = current.copy(
                    parentName = profile.parentName,
                    children = profile.children,
                    selectedChildId = selected.id,
                )
                sessionValue = updated
                _appState.value = AppState.Ready(updated)
                store.save(
                    updated.token,
                    false,
                    updated.parentName,
                    updated.children,
                    selected.id,
                    cookiesSchool = updated.cookiesSchool,
                    cookiesUchebnik = updated.cookiesUchebnik,
                )
                if (selected.id != current.selectedChildId) {
                    repository = RemoteRepository(
                        api,
                        updated.token,
                        selected.id,
                        selected.personId,
                        cookies = updated.cookiesSchool,
                    )
                    clearCaches()
                    reloadAll()
                }
            } catch (error: Exception) {
                if (error is MeshApi.MeshException && error.status == 401) {
                    expireSession(error.message)
                } else if (!silent) {
                    _messages.tryEmit(describe(error))
                }
            }
        }
    }

    private suspend fun expireSession(message: String) {
        DebugLog.w("AUTH", "Сессия истекла: $message")
        store.clear()
        repository = null
        sessionValue = null
        clearCaches()
        _appState.value = AppState.Login(message)
    }

    private fun activate(session: Session, repo: MeshRepository) {
        sessionValue = session
        repository = repo
        if (!session.isDemo) {
            WebCookies.install(session.cookiesSchool, session.cookiesUchebnik, session.token)
        }
        _cdzSessionFull.value = hasFullCdzSession(session)
        val cookieNames = cookieNames(session.cookiesSchool).ifEmpty { listOf("нет") }
        val uchebnikNames = cookieNames(session.cookiesUchebnik).ifEmpty { listOf("нет") }
        DebugLog.i(
            "AUTH",
            "Cookie сессии: school=${cookieNames.joinToString(",")} " +
                "uchebnik=${uchebnikNames.joinToString(",")} " +
                "cdzFull=${_cdzSessionFull.value}",
        )
        _selectedDate.value = LocalDate.now()
        _scheduleWeekStart.value = DateText.mondayOf(LocalDate.now())
        _homeworkWeekStart.value = DateText.mondayOf(LocalDate.now())
        _appState.value = AppState.Ready(session)
        clearCaches()
        reloadAll()
    }

    private fun hasFullCdzSession(session: Session): Boolean {
        if (session.isDemo) return true
        // Для /acl/api/session/v2/refresh нужен именно Session-Id-External
        // на uchebnik.mos.ru. На school.mos.ru такая cookie недействительна
        // и может ломать launcher, поэтому её там не учитываем.
        return cookieNames(session.cookiesUchebnik).any { it == "Session-Id-External" }
    }

    private fun cookieNames(raw: String): List<String> =
        raw.split(';').mapNotNull { part ->
            val index = part.indexOf('=')
            if (index <= 0) null else part.substring(0, index).trim().ifBlank { null }
        }

    private fun reloadAll() {
        if (repository == null) return
        DebugLog.d("DATA", "Полная перезагрузка данных")
        loadDiary(force = true)
        loadWeek(force = true)
        loadHomeworks(force = true)
        loadMarks(force = true)
    }

    // ---------------------------------------------------------------- дневник --

    fun selectDate(date: LocalDate) {
        _selectedDate.value = date
        loadDiary()
    }

    fun shiftDiaryWeek(weeks: Long) {
        selectDate(_selectedDate.value.plusWeeks(weeks))
    }

    fun loadDiary(force: Boolean = false) {
        val repo = repository ?: return
        val date = _selectedDate.value
        val cached = diaryCache[date]
        if (!force && cached != null && isFresh(cached)) {
            _diaryState.value = UiState.Data(cached.value)
            return
        }
        diaryJob?.cancel()
        _diaryState.value = UiState.Loading
        diaryJob = viewModelScope.launch {
            try {
                val lessonsResult = runCatching { scheduleFor(date, force) }
                val homeworksResult = runCatching { homeworksFor(date, date, force) }
                val marksResult = runCatching { repo.marks(date, date) }

                val lessons = lessonsResult.getOrThrow()
                val homeworks = homeworksResult.getOrDefault(emptyList())
                val marks = marksResult.getOrDefault(emptyList())

                val merged = lessons.map { lesson ->
                    if (lesson.homework.isNullOrBlank()) {
                        val match = homeworks.firstOrNull { it.subject == lesson.subject }
                        if (match != null) lesson.copy(homework = match.description) else lesson
                    } else {
                        lesson
                    }
                }
                val day = DiaryDay(date, merged, homeworks, marks)
                diaryCache[date] = CacheEntry(day, System.currentTimeMillis())
                _diaryState.value = UiState.Data(day)
            } catch (error: Exception) {
                if (!handleAuth(error)) {
                    _diaryState.value = UiState.Error(describe(error))
                }
            }
        }
    }

    // -------------------------------------------------------------- расписание --

    fun shiftScheduleWeek(weeks: Long) {
        _scheduleWeekStart.value = _scheduleWeekStart.value.plusWeeks(weeks)
        loadWeek()
    }

    fun loadWeek(force: Boolean = false) {
        val repo = repository ?: return
        val monday = _scheduleWeekStart.value
        weekJob?.cancel()
        _weekState.value = UiState.Loading
        weekJob = viewModelScope.launch {
            try {
                val results = supervisorScope {
                    (0L..6L).map { offset ->
                        val date = monday.plusDays(offset)
                        async { date to runCatching { scheduleFor(date, force) } }
                    }.map { it.await() }
                }
                val firstError = results.firstNotNullOfOrNull { it.second.exceptionOrNull() }
                if (results.all { it.second.isFailure } && firstError != null) {
                    throw firstError
                }
                val days = results.map { (date, result) -> date to result.getOrDefault(emptyList()) }
                _weekState.value = UiState.Data(WeekSchedule(days))
            } catch (error: Exception) {
                if (!handleAuth(error)) {
                    _weekState.value = UiState.Error(describe(error))
                }
            }
        }
    }

    // ---------------------------------------------------------------- домашние --

    fun shiftHomeworkWeek(weeks: Long) {
        _homeworkWeekStart.value = _homeworkWeekStart.value.plusWeeks(weeks)
        loadHomeworks()
    }

    fun loadHomeworks(force: Boolean = false) {
        val repo = repository ?: return
        val from = _homeworkWeekStart.value
        val to = from.plusDays(6)
        val cached = homeworkCache[Pair(from, to)]
        if (!force && cached != null && isFresh(cached)) {
            _homeworkState.value = UiState.Data(cached.value)
            loadCdzResults(cached.value, force = false)
            return
        }
        homeworkJob?.cancel()
        _homeworkState.value = UiState.Loading
        homeworkJob = viewModelScope.launch {
            try {
                val items = homeworksFor(from, to, force)
                _homeworkState.value = UiState.Data(items)
                loadCdzResults(items, force = force)
            } catch (error: Exception) {
                if (!handleAuth(error)) {
                    _homeworkState.value = UiState.Error(describe(error))
                }
            }
        }
    }

    private fun loadCdzResults(items: List<Homework>, force: Boolean) {
        val repo = repository ?: return
        val tasks = items
            .flatMap { homework ->
                homework.cdzMaterials.mapNotNull { material ->
                    if (homework.homeworkEntryId <= 0 || material.uuid.isBlank()) {
                        null
                    } else {
                        homework.homeworkEntryId to material.uuid
                    }
                }
            }
            .distinct()
        if (tasks.isEmpty()) {
            cdzResultsJob?.cancel()
            _cdzResults.value = emptyMap()
            return
        }

        val cached = tasks.mapNotNull { (entry, uuid) ->
            val key = "$entry:$uuid"
            val hit = cdzResultCache[key]
            val value = hit?.value
            if (hit != null && value != null && isFresh(hit)) key to value else null
        }.toMap()
        if (cached.isNotEmpty()) {
            _cdzResults.value = _cdzResults.value + cached
        }

        val pending = tasks.filter { (entry, uuid) ->
            val hit = cdzResultCache["$entry:$uuid"]
            force || hit == null || !isFresh(hit)
        }
        if (pending.isEmpty()) return

        cdzResultsJob?.cancel()
        cdzResultsJob = viewModelScope.launch {
            supervisorScope {
                val limiter = Semaphore(4)
                pending.map { (entry, uuid) ->
                    async {
                        limiter.withPermit {
                            val key = "$entry:$uuid"
                            val result = try {
                                repo.cdzResult(entry, uuid)
                            } catch (cancel: CancellationException) {
                                throw cancel
                            } catch (error: Exception) {
                                DebugLog.w(
                                    "CDZ",
                                    "Статус ${uuid.take(8)}: ${error.javaClass.simpleName}",
                                )
                                null
                            }
                            cdzResultCache[key] = CacheEntry(result, System.currentTimeMillis())
                            key to result
                        }
                    }
                }.forEach { deferred ->
                    val (key, result) = deferred.await()
                    if (result != null) {
                        _cdzResults.value = _cdzResults.value + (key to result)
                    }
                }
            }
        }
    }

    fun toggleHomework(item: Homework) {
        val current = (_homeworkState.value as? UiState.Data)?.value ?: return
        val target = !item.isDone
        val updated = current.map { if (it.id == item.id) it.copy(isDone = target) else it }
        _homeworkState.value = UiState.Data(updated)
        val from = _homeworkWeekStart.value
        homeworkCache[Pair(from, from.plusDays(6))] = CacheEntry(updated, System.currentTimeMillis())
        updateDiaryHomework(item.id, target)

        viewModelScope.launch {
            try {
                repository?.setHomeworkDone(item, target)
            } catch (error: Exception) {
                val reverted = (_homeworkState.value as? UiState.Data)?.value?.map {
                    if (it.id == item.id) it.copy(isDone = !target) else it
                }
                if (reverted != null) _homeworkState.value = UiState.Data(reverted)
                updateDiaryHomework(item.id, !target)
                _messages.tryEmit("Не удалось сохранить отметку: ${describe(error)}")
            }
        }
    }

    private fun updateDiaryHomework(id: String, done: Boolean) {
        val day = (_diaryState.value as? UiState.Data)?.value ?: return
        if (day.homeworks.none { it.id == id }) return
        val updated = day.copy(homeworks = day.homeworks.map { if (it.id == id) it.copy(isDone = done) else it })
        _diaryState.value = UiState.Data(updated)
        diaryCache[day.date] = CacheEntry(updated, System.currentTimeMillis())
    }

    // ------------------------------------------------------------------ оценки --

    fun loadMarks(force: Boolean = false) {
        val repo = repository ?: return
        val cached = marksCache
        if (!force && cached != null && isFresh(cached)) {
            _marksState.value = UiState.Data(cached.value)
            return
        }
        marksJob?.cancel()
        _marksState.value = UiState.Loading
        marksJob = viewModelScope.launch {
            try {
                val today = LocalDate.now()
                val from = today.minusDays(45)
                val to = today.plusDays(7)
                val subjectsResult = runCatching { repo.subjectMarks() }
                val marksResult = runCatching { repo.marks(from, to) }

                if (subjectsResult.isFailure && marksResult.isFailure) {
                    throw subjectsResult.exceptionOrNull() ?: marksResult.exceptionOrNull()
                        ?: IllegalStateException("Не удалось загрузить оценки")
                }
                val marks = marksResult.getOrDefault(emptyList())
                var subjects = subjectsResult.getOrDefault(emptyList())
                if (subjects.isEmpty()) subjects = groupSubjects(marks)

                val data = MarksData(subjects, marks, from, to)
                marksCache = CacheEntry(data, System.currentTimeMillis())
                _marksState.value = UiState.Data(data)
            } catch (error: Exception) {
                if (!handleAuth(error)) {
                    _marksState.value = UiState.Error(describe(error))
                }
            }
        }
    }

    // ------------------------------------------------------------- фото урока --

    fun uploadLessonPhotos(lesson: Lesson, photos: List<Uri>) {
        if (photos.isEmpty()) return
        val scheduleItemId = lesson.scheduleItemId
        if (scheduleItemId == null || scheduleItemId <= 0) {
            _lessonPhotoState.value = LessonPhotoState(
                lessonId = lesson.id,
                status = LessonPhotoStatus.Error,
                message = "Не удалось определить урок. Обновите расписание и попробуйте снова.",
            )
            return
        }
        val repo = repository ?: return
        photoJob?.cancel()
        _lessonPhotoState.value = LessonPhotoState(
            lessonId = lesson.id,
            status = LessonPhotoStatus.Uploading,
        )
        DebugLog.i(
            "PHOTO",
            "Загрузка ${photos.size} фото к уроку ${lesson.subject} (id=$scheduleItemId)",
        )
        photoJob = viewModelScope.launch {
            try {
                val files = withContext(Dispatchers.IO) {
                    photos.map { readLessonPhoto(it) }
                }
                repo.uploadLessonPhotos(scheduleItemId, files)
                DebugLog.i("PHOTO", "Фото прикреплены: ${files.size} шт.")
                _lessonPhotoState.value = LessonPhotoState(
                    lessonId = lesson.id,
                    status = LessonPhotoStatus.Success,
                    message = if (files.size == 1) {
                        "Фото прикреплено к уроку."
                    } else {
                        "Фото прикреплены к уроку (${files.size})."
                    },
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                DebugLog.e("PHOTO", "Не удалось прикрепить фото", error)
                if (!handleAuth(error)) {
                    _lessonPhotoState.value = LessonPhotoState(
                        lessonId = lesson.id,
                        status = LessonPhotoStatus.Error,
                        message = describe(error),
                    )
                }
            }
        }
    }

    fun resetLessonPhotoState() {
        if (_lessonPhotoState.value.status == LessonPhotoStatus.Uploading) return
        _lessonPhotoState.value = LessonPhotoState()
    }

    private fun readLessonPhoto(uri: Uri): LessonPhotoFile {
        val resolver = getApplication<Application>().contentResolver
        val mime = resolver.getType(uri)
            ?.trim()
            ?.lowercase()
            .orEmpty()
            .ifBlank { "image/jpeg" }
        if (!mime.startsWith("image/")) {
            throw MeshApi.MeshException(
                400,
                "photo-type",
                "Можно прикреплять только фотографии.",
            )
        }

        val displayName = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull()
        val fallbackExtension = MimeTypeMap.getSingleton()
            .getExtensionFromMimeType(mime)
            ?: "jpg"
        var name = displayName
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            ?.trim()
            .orEmpty()
        name = when {
            name.isBlank() -> "photo.$fallbackExtension"
            !name.contains('.') -> "$name.$fallbackExtension"
            else -> name
        }

        val bytes = try {
            resolver.openInputStream(uri)?.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxLessonPhotoBytes) {
                        throw MeshApi.MeshException(
                            413,
                            "photo-too-large",
                            "Фото больше 25 МБ. Выберите файл поменьше.",
                        )
                    }
                    output.write(buffer, 0, read)
                }
                output.toByteArray()
            } ?: throw IOException("empty photo stream")
        } catch (error: MeshApi.MeshException) {
            throw error
        } catch (error: Exception) {
            throw MeshApi.MeshException(
                400,
                "photo-read",
                "Не удалось прочитать фото. Попробуйте другое.",
            )
        }
        if (bytes.isEmpty()) {
            throw MeshApi.MeshException(400, "photo-empty", "Фото пустое. Выберите другое.")
        }
        return LessonPhotoFile(name = name, mimeType = mime, bytes = bytes)
    }

    // -------------------------------------------------------------- олимпиады --
    fun setOlympiadScope(mine: Boolean) {
        if (_olympiadScopeMine.value == mine) return
        _olympiadScopeMine.value = mine
        loadOlympiads()
    }

    fun loadOlympiads(force: Boolean = false) {
        val repo = repository ?: return
        val mine = _olympiadScopeMine.value
        val cached = olympiadsCache[mine]
        if (!force && cached != null && isFresh(cached)) {
            _olympiadsState.value = UiState.Data(cached.value)
            return
        }
        olympiadsJob?.cancel()
        _olympiadsState.value = UiState.Loading
        olympiadsJob = viewModelScope.launch {
            try {
                val items = repo.olympiads(mine)
                olympiadsCache[mine] = CacheEntry(items, System.currentTimeMillis())
                _olympiadsState.value = UiState.Data(items)
            } catch (error: Exception) {
                if (!handleAuth(error)) {
                    _olympiadsState.value = UiState.Error(describe(error))
                }
            }
        }
    }

    fun loadOlympiadDetail(item: Olympiad) {
        val repo = repository ?: return
        lastOlympiad = item
        olympiadDetailJob?.cancel()
        _olympiadDetail.value = UiState.Loading
        olympiadDetailJob = viewModelScope.launch {
            try {
                val extra = repo.olympiadExtra(item.id)
                _olympiadDetail.value = UiState.Data(
                    OlympiadDetails(
                        olympiad = item,
                        description = extra.description,
                        result = extra.result,
                    )
                )
            } catch (error: Exception) {
                if (!handleAuth(error)) {
                    _olympiadDetail.value = UiState.Error(describe(error))
                }
            }
        }
    }

    fun retryOlympiadDetail() {
        lastOlympiad?.let { loadOlympiadDetail(it) }
    }

    fun dismissOlympiadDetail() {
        olympiadDetailJob?.cancel()
        _olympiadDetail.value = null
    }

    // -------------------------------------------------------------- портфолио --

    fun loadPortfolio(force: Boolean = false) {
        val repo = repository ?: return
        val cached = portfolioCache
        if (!force && cached != null && isFresh(cached)) {
            _portfolioState.value = UiState.Data(cached.value)
            return
        }
        portfolioJob?.cancel()
        _portfolioState.value = UiState.Loading
        portfolioJob = viewModelScope.launch {
            try {
                val data = repo.portfolio()
                portfolioCache = CacheEntry(data, System.currentTimeMillis())
                _portfolioState.value = UiState.Data(data)
            } catch (error: Exception) {
                if (!handleAuth(error)) {
                    _portfolioState.value = UiState.Error(describe(error))
                }
            }
        }
    }

    private fun groupSubjects(marks: List<Mark>): List<SubjectSummary> =
        marks.groupBy { it.subject }
            .map { (name, items) ->
                val numbers = items.mapNotNull { it.value.toDoubleOrNull() }
                SubjectSummary(
                    id = name,
                    name = name,
                    average = if (numbers.isEmpty()) null else numbers.average(),
                    yearMark = null,
                    periods = emptyList(),
                    marks = items.sortedByDescending { it.date },
                )
            }
            .sortedBy { it.name }

    // -------------------------------------------------------------- внутреннее --

    private suspend fun scheduleFor(date: LocalDate, force: Boolean): List<Lesson> {
        val repo = repository ?: return emptyList()
        val cached = scheduleCache[date]
        if (!force && cached != null && isFresh(cached)) return cached.value
        val lessons = repo.schedule(date)
        scheduleCache[date] = CacheEntry(lessons, System.currentTimeMillis())
        return lessons
    }

    private suspend fun homeworksFor(
        from: LocalDate,
        to: LocalDate,
        force: Boolean,
    ): List<Homework> {
        val repo = repository ?: return emptyList()
        val key = Pair(from, to)
        val cached = homeworkCache[key]
        if (!force && cached != null && isFresh(cached)) return cached.value
        val items = repo.homeworks(from, to)
        homeworkCache[key] = CacheEntry(items, System.currentTimeMillis())
        return items
    }

    private fun isFresh(entry: CacheEntry<*>): Boolean =
        System.currentTimeMillis() - entry.at < cacheTtl

    // ------------------------------------------------------ вложения и ЦДЗ --

    fun openAttachment(attachment: HomeworkAttachment) {
        val repo = repository ?: return
        if (attachment.url.isBlank()) {
            _attachmentView.value = AttachmentViewState.Error(
                "У этого вложения нет ссылки для открытия.",
            )
            return
        }
        attachmentJob?.cancel()
        _attachmentView.value = AttachmentViewState.Loading(attachment.name)
        DebugLog.i("FILE", "Открытие вложения: ${attachment.name}")
        attachmentJob = viewModelScope.launch {
            try {
                val file = repo.downloadAttachment(attachment.url)
                val mime = file.mimeType.ifBlank { attachment.mimeType.orEmpty() }
                _attachmentView.value = AttachmentViewState.Ready(
                    name = attachment.name.ifBlank { file.fileName.orEmpty() },
                    url = attachment.url,
                    mimeType = mime.ifBlank { "application/octet-stream" },
                    bytes = file.bytes,
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                DebugLog.e("FILE", "Не удалось открыть вложение", error)
                if (!handleAuth(error)) {
                    _attachmentView.value = AttachmentViewState.Error(describe(error))
                }
            }
        }
    }

    fun dismissAttachment() {
        attachmentJob?.cancel()
        _attachmentView.value = AttachmentViewState.Idle
    }

    fun requestWebLogin() {
        _webLoginRequest.value = true
    }

    fun dismissWebLogin() {
        _webLoginRequest.value = false
    }

    /** Повторный запуск после входа через сайт или пустой страницы. */
    fun retryCdz() {
        val request = lastCdzRequest ?: return
        openCdz(request.first, request.second)
    }

    fun openCdz(homework: Homework, material: CdzMaterial) {
        val repo = repository ?: return
        lastCdzRequest = homework to material
        if (homework.homeworkEntryId <= 0) {
            _cdzView.value = CdzViewState.Error(
                "МЭШ не передал идентификатор домашнего задания. Обновите список заданий.",
            )
            return
        }
        if (material.uuid.isBlank()) {
            _cdzView.value = CdzViewState.Error("У материала ЦДЗ нет идентификатора.")
            return
        }
        // Без SSO-сессии экзамен на uchebnik.mos.ru показывает белый экран.
        // Сразу предлагаем войти через сайт, не доводя до пустой страницы.
        if (!cdzSessionFull.value && sessionValue?.isDemo != true) {
            DebugLog.i("CDZ", "Нет полной сессии — предлагаем вход через сайт МЭШ")
            requestWebLogin()
        }
        cdzJob?.cancel()
        llmJob?.cancel()
        _llmState.value = LlmState.Idle
        _cdzView.value = CdzViewState.Loading(material.title)
        cdzContext = homework.homeworkEntryId to material.uuid
        DebugLog.i("CDZ", "Открытие ЦДЗ: ${material.title}")
        cdzJob = viewModelScope.launch {
            try {
                val url = repo.launchCdz(homework.homeworkEntryId, material.uuid)
                _cdzView.value = CdzViewState.Ready(material.title, url)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                DebugLog.e("CDZ", "Не удалось открыть ЦДЗ", error)
                if (!handleAuth(error)) {
                    _cdzView.value = CdzViewState.Error(describe(error))
                }
            }
        }
    }

    fun dismissCdz() {
        cdzJob?.cancel()
        llmJob?.cancel()
        _cdzView.value = CdzViewState.Idle
        _llmState.value = LlmState.Idle
        val context = cdzContext
        cdzContext = null
        if (context != null) refreshCdzResult(context.first, context.second)
    }

    /** После закрытия ЦДЗ перечитываем статус: попытка могла завершиться. */
    private fun refreshCdzResult(homeworkEntryId: Long, materialId: String) {
        val repo = repository ?: return
        val key = "$homeworkEntryId:$materialId"
        cdzResultCache.remove(key)
        viewModelScope.launch {
            try {
                val result = repo.cdzResult(homeworkEntryId, materialId)
                cdzResultCache[key] = CacheEntry(result, System.currentTimeMillis())
                _cdzResults.value = if (result == null) {
                    _cdzResults.value - key
                } else {
                    _cdzResults.value + (key to result)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                DebugLog.w("CDZ", "Статус после закрытия: ${error.javaClass.simpleName}")
            }
        }
    }

    fun askLlm(title: String, materialText: String) {
        val settings = _llmSettings.value
        if (!settings.isConfigured) {
            _llmState.value = LlmState.Error(
                "Укажите API-ключ в профиле — и можно будет спросить ИИ по заданию.",
            )
            return
        }
        llmJob?.cancel()
        _llmState.value = LlmState.Loading
        llmJob = viewModelScope.launch {
            try {
                val answer = llm.analyze(settings, title, materialText)
                _llmState.value = LlmState.Ready(answer)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                DebugLog.e("LLM", "Не удалось получить ответ", error)
                _llmState.value = LlmState.Error(describe(error))
            }
        }
    }

    fun resetLlm() {
        llmJob?.cancel()
        _llmState.value = LlmState.Idle
    }

    fun setLlmSettings(settings: LlmSettings) {
        val clean = settings.copy(
            apiKey = settings.apiKey.trim(),
            baseUrl = settings.baseUrl.trim().ifBlank { LlmSettings().baseUrl },
            model = settings.model.trim().ifBlank { LlmSettings().model },
        )
        _llmSettings.value = clean
        viewModelScope.launch { preferences.setLlmSettings(clean) }
        DebugLog.i("LLM", "Настройки ИИ сохранены (ключ ${if (clean.apiKey.isBlank()) "не задан" else "задан"})")
    }

    private fun clearCaches() {
        scheduleCache.clear()
        diaryCache.clear()
        homeworkCache.clear()
        marksCache = null
        olympiadsCache.clear()
        portfolioCache = null
        cdzResultCache.clear()
        cdzContext = null
        olympiadsJob?.cancel()
        portfolioJob?.cancel()
        olympiadDetailJob?.cancel()
        photoJob?.cancel()
        attachmentJob?.cancel()
        cdzJob?.cancel()
        cdzResultsJob?.cancel()
        llmJob?.cancel()
        api.resetAttachmentCache()
        _olympiadsState.value = UiState.Loading
        _portfolioState.value = UiState.Loading
        _olympiadDetail.value = null
        _lessonPhotoState.value = LessonPhotoState()
        _attachmentView.value = AttachmentViewState.Idle
        _cdzView.value = CdzViewState.Idle
        _cdzResults.value = emptyMap()
        _llmState.value = LlmState.Idle
        lastOlympiad = null
    }

    private suspend fun handleAuth(error: Throwable): Boolean {
        if (error is MeshApi.MeshException && error.status == 401) {
            expireSession(error.message)
            return true
        }
        return false
    }

    private fun describe(error: Throwable): String = when (error) {
        is MeshApi.MeshException -> error.message
        is UnknownHostException,
        is ConnectException,
        is SocketTimeoutException,
        -> "Нет подключения к school.mos.ru. Проверьте интернет."
        is IOException -> "Ошибка сети. Попробуйте ещё раз."
        else -> error.message ?: "Неизвестная ошибка"
    }

    // Для экрана профиля.
    fun currentSession(): Session? = sessionValue

    fun currentChild(): Child? = sessionValue?.child

    fun currentProfile(): Profile? = sessionValue?.let {
        Profile(parentName = it.parentName, children = it.children)
    }
}
