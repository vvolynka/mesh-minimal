package ru.mesh.minimal.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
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
import ru.mesh.minimal.data.Lesson
import ru.mesh.minimal.data.WeekSchedule
import ru.mesh.minimal.ui.DateText
import ru.mesh.minimal.ui.MainViewModel
import ru.mesh.minimal.ui.UiState
import ru.mesh.minimal.ui.components.AvatarButton
import ru.mesh.minimal.ui.components.EmptyPane
import ru.mesh.minimal.ui.components.ErrorPane
import ru.mesh.minimal.ui.components.GradeBadge
import ru.mesh.minimal.ui.components.LessonDetailSheet
import ru.mesh.minimal.ui.components.LoadingPane
import ru.mesh.minimal.ui.components.RefreshButton
import ru.mesh.minimal.ui.components.ScreenTitle
import ru.mesh.minimal.ui.components.WeekNavigator
import ru.mesh.minimal.ui.components.plural
import ru.mesh.minimal.ui.theme.subjectColor

@Composable
fun ScheduleScreen(
    vm: MainViewModel,
    child: Child?,
    onProfile: () -> Unit,
) {
    val monday by vm.scheduleWeekStart.collectAsStateWithLifecycle()
    val state by vm.weekState.collectAsStateWithLifecycle()
    val photoState by vm.lessonPhotoState.collectAsStateWithLifecycle()
    var selectedLesson by remember { mutableStateOf<Lesson?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            ScreenTitle(
                title = "Расписание",
                subtitle = child?.let { "${it.className} · ${it.schoolName}" } ?: "Нет профиля ученика",
                actions = {
                    RefreshButton { vm.loadWeek(force = true) }
                    AvatarButton(child?.name ?: "?", onProfile)
                },
            )
        }
        item {
            WeekNavigator(
                monday = monday,
                onPrevious = { vm.shiftScheduleWeek(-1) },
                onNext = { vm.shiftScheduleWeek(1) },
            )
        }

        when (val current = state) {
            UiState.Loading -> item { LoadingPane() }
            is UiState.Error -> item {
                ErrorPane(current.message, onRetry = { vm.loadWeek(force = true) })
            }

            is UiState.Data -> {
                val week = current.value
                val daysWithLessons = week.days.filter { it.second.isNotEmpty() }
                if (daysWithLessons.isEmpty()) {
                    item {
                        EmptyPane(
                            icon = Icons.Outlined.CalendarMonth,
                            title = "Расписание пустое",
                            text = "На этой неделе уроков нет или расписание ещё не опубликовано.",
                        )
                    }
                } else {
                    val total = daysWithLessons.sumOf { it.second.size }
                    item {
                        Text(
                            text = plural(total, "урок", "урока", "уроков") + " на неделе",
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    daysWithLessons.forEach { (date, lessons) ->
                        item(key = "header-$date") {
                            DayHeader(date = date, count = lessons.size)
                        }
                        items(lessons, key = { it.id }) { lesson ->
                            ScheduleRow(lesson = lesson, onClick = { selectedLesson = lesson })
                        }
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
}

@Composable
private fun DayHeader(date: java.time.LocalDate, count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = DateText.relative(date),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = plural(count, "урок", "урока", "уроков"),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ScheduleRow(lesson: Lesson, onClick: () -> Unit) {
    val accent = subjectColor(lesson.subject)
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.width(46.dp)) {
                Text(
                    text = DateText.time(lesson.begin),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = DateText.time(lesson.end),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = lesson.subject,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = buildList {
                    lesson.room?.takeIf { it.isNotBlank() }?.let { add("каб. $it") }
                    lesson.teacher?.takeIf { it.isNotBlank() }?.let { add(it) }
                }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (lesson.marks.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    lesson.marks.take(2).forEach { GradeBadge(it, small = true) }
                }
            }
        }
    }
}
