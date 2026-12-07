package ru.mesh.minimal.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assignment
import androidx.compose.material.icons.outlined.Grade
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.mesh.minimal.data.Child
import ru.mesh.minimal.data.DiaryDay
import ru.mesh.minimal.data.Lesson
import ru.mesh.minimal.data.Mark
import ru.mesh.minimal.ui.DateText
import ru.mesh.minimal.ui.MainViewModel
import ru.mesh.minimal.ui.UiState
import ru.mesh.minimal.ui.components.AvatarButton
import ru.mesh.minimal.ui.components.EmptyPane
import ru.mesh.minimal.ui.components.ErrorPane
import ru.mesh.minimal.ui.components.GradeBadge
import ru.mesh.minimal.ui.components.LessonDetailSheet
import ru.mesh.minimal.ui.components.LoadingPane
import ru.mesh.minimal.ui.components.MarkDetailSheet
import ru.mesh.minimal.ui.components.Pill
import ru.mesh.minimal.ui.components.RefreshButton
import ru.mesh.minimal.ui.components.ScreenTitle
import ru.mesh.minimal.ui.components.WeekNavigator
import ru.mesh.minimal.ui.components.WeekStrip
import ru.mesh.minimal.ui.components.plural
import ru.mesh.minimal.ui.theme.subjectColor

@Composable
fun DiaryScreen(
    vm: MainViewModel,
    child: Child?,
    onProfile: () -> Unit,
) {
    val selectedDate by vm.selectedDate.collectAsStateWithLifecycle()
    val state by vm.diaryState.collectAsStateWithLifecycle()
    val photoState by vm.lessonPhotoState.collectAsStateWithLifecycle()
    val monday = remember(selectedDate) { DateText.mondayOf(selectedDate) }

    var selectedLesson by remember { mutableStateOf<Lesson?>(null) }
    var selectedMark by remember { mutableStateOf<Mark?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenTitle(
                title = "Дневник",
                subtitle = child?.let { "${it.firstName} · ${it.className}" }
                    ?: "Нет профиля ученика",
                actions = {
                    RefreshButton { vm.loadDiary(force = true) }
                    AvatarButton(child?.name ?: "?", onProfile)
                },
            )
        }

        item {
            WeekNavigator(
                monday = monday,
                onPrevious = { vm.shiftDiaryWeek(-1) },
                onNext = { vm.shiftDiaryWeek(1) },
            )
        }

        item {
            WeekStrip(
                monday = monday,
                selected = selectedDate,
                onSelect = vm::selectDate,
            )
        }

        item {
            Text(
                text = DateText.relative(selectedDate),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        when (val current = state) {
            UiState.Loading -> item { LoadingPane() }
            is UiState.Error -> item {
                ErrorPane(message = current.message, onRetry = { vm.loadDiary(force = true) })
            }

            is UiState.Data -> {
                val day = current.value
                if (day.lessons.isEmpty() && day.homeworks.isEmpty()) {
                    item {
                        EmptyPane(
                            icon = Icons.Outlined.School,
                            title = "Уроков нет",
                            text = "В этот день занятий нет или расписание ещё не опубликовано.",
                        )
                    }
                } else {
                    item { DaySummary(day) }
                    val attached = day.lessons.flatMap { it.marks }.toSet()
                    val extraMarks = day.marks.filter { it.value !in attached }
                    if (extraMarks.isNotEmpty()) {
                        item {
                            MarksStrip(extraMarks) { selectedMark = it }
                        }
                    }
                    items(day.lessons, key = { it.id }) { lesson ->
                        LessonCard(lesson = lesson, onClick = { selectedLesson = lesson })
                    }
                }
            }
        }
    }

    selectedLesson?.let { lesson ->
        LessonDetailSheet(
            lesson = lesson,
            photoState = photoState,
            onUploadPhotos = { vm.uploadLessonPhotos(lesson, it) },
            onResetPhotos = vm::resetLessonPhotoState,
            onDismiss = {
                vm.resetLessonPhotoState()
                selectedLesson = null
            },
        )
    }
    selectedMark?.let { mark ->
        MarkDetailSheet(mark = mark, onDismiss = { selectedMark = null })
    }
}

@Composable
private fun DaySummary(day: DiaryDay) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Pill(
            text = plural(day.lessons.size, "урок", "урока", "уроков"),
            icon = Icons.Outlined.Schedule,
        )
        if (day.homeworks.isNotEmpty()) {
            Pill(
                text = plural(day.homeworks.size, "задание", "задания", "заданий"),
                icon = Icons.Outlined.Assignment,
            )
        }
        if (day.marks.isNotEmpty()) {
            Pill(
                text = plural(day.marks.size, "оценка", "оценки", "оценок"),
                icon = Icons.Outlined.Grade,
            )
        }
    }
}

@Composable
private fun MarksStrip(marks: List<Mark>, onClick: (Mark) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        marks.forEach { mark ->
            Surface(
                onClick = { onClick(mark) },
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(14.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GradeBadge(mark.value, small = true)
                    Column {
                        Text(
                            mark.subject,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!mark.controlForm.isNullOrBlank()) {
                            Text(
                                mark.controlForm,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LessonCard(lesson: Lesson, onClick: () -> Unit) {
    val accent = subjectColor(lesson.subject)
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
    ) {
        Row(
            modifier = Modifier
                .padding(14.dp)
                .height(IntrinsicSize.Min),
        ) {
            Column(
                modifier = Modifier.width(52.dp),
                horizontalAlignment = Alignment.Start,
            ) {
                Text(
                    text = DateText.time(lesson.begin).ifBlank { "—" },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = DateText.time(lesson.end),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Box(
                modifier = Modifier
                    .padding(horizontal = 10.dp)
                    .width(3.dp)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.85f))
            )

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = lesson.subject,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (lesson.marks.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            lesson.marks.take(4).forEach { value ->
                                GradeBadge(value, small = true)
                            }
                        }
                    }
                }

                val meta = buildList {
                    lesson.teacher?.takeIf { it.isNotBlank() }?.let { add(it) }
                    lesson.room?.takeIf { it.isNotBlank() }?.let { add("каб. $it") }
                }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (!lesson.topic.isNullOrBlank() && lesson.homework.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = lesson.topic,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (!lesson.homework.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 36.dp)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Assignment,
                                contentDescription = null,
                                modifier = Modifier
                                    .padding(top = 1.dp)
                                    .size(15.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = lesson.homework,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (lesson.isControl) {
                    Spacer(Modifier.height(8.dp))
                    Pill(
                        text = "Контрольная работа",
                        container = MaterialTheme.colorScheme.errorContainer,
                        content = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }
    }
}
