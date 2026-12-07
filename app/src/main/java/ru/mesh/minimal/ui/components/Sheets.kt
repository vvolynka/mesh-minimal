package ru.mesh.minimal.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.mesh.minimal.data.Lesson
import ru.mesh.minimal.data.Mark
import ru.mesh.minimal.data.OlympiadDetails
import ru.mesh.minimal.data.OlympiadResult
import ru.mesh.minimal.data.OlympiadStatus
import ru.mesh.minimal.ui.DateText
import ru.mesh.minimal.ui.LessonPhotoState
import ru.mesh.minimal.ui.UiState
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LessonDetailSheet(
    lesson: Lesson,
    photoState: LessonPhotoState,
    onUploadPhotos: (List<android.net.Uri>) -> Unit,
    onResetPhotos: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            Text(lesson.subject, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(6.dp))
            Text(
                "${DateText.time(lesson.begin)} – ${DateText.time(lesson.end)} · кабинет ${lesson.room ?: "—"}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!lesson.teacher.isNullOrBlank()) {
                Text(
                    lesson.teacher,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!lesson.topic.isNullOrBlank()) {
                Spacer(Modifier.height(16.dp))
                Text("Тема урока", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(4.dp))
                Text(lesson.topic, style = MaterialTheme.typography.bodyLarge)
            }
            if (lesson.marks.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text("Оценки", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    lesson.marks.forEach { GradeBadge(it) }
                }
            }
            if (!lesson.homework.isNullOrBlank()) {
                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Spacer(Modifier.height(16.dp))
                Text("Домашнее задание", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Text(lesson.homework, style = MaterialTheme.typography.bodyLarge)
            }
            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Spacer(Modifier.height(16.dp))
            LessonPhotoSection(
                lesson = lesson,
                state = photoState,
                onUpload = onUploadPhotos,
                onReset = onResetPhotos,
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MarkDetailSheet(
    mark: Mark,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GradeBadge(mark.value)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(mark.subject, style = MaterialTheme.typography.titleLarge)
                    Text(
                        DateText.long(mark.date),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!mark.controlForm.isNullOrBlank()) Pill(mark.controlForm)
                Pill("Вес ${formatWeight(mark.weight)}")
                if (mark.isExam) Pill("Экзамен")
            }
            if (!mark.comment.isNullOrBlank()) {
                Spacer(Modifier.height(16.dp))
                Text("Комментарий учителя", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(4.dp))
                Text(mark.comment, style = MaterialTheme.typography.bodyLarge)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

private fun formatWeight(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OlympiadDetailSheet(
    state: UiState<OlympiadDetails>,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            when (state) {
                UiState.Loading -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Загружаем олимпиаду…", style = MaterialTheme.typography.bodyMedium)
                    }
                }

                is UiState.Error -> {
                    Text(
                        text = "Не удалось открыть олимпиаду",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    androidx.compose.material3.TextButton(onClick = onRetry) {
                        Text("Повторить")
                    }
                }

                is UiState.Data -> OlympiadDetailContent(state.value)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OlympiadDetailContent(details: OlympiadDetails) {
    val olympiad = details.olympiad
    Row(verticalAlignment = Alignment.Top) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = olympiad.name,
                style = MaterialTheme.typography.headlineSmall,
            )
            Spacer(Modifier.height(8.dp))
            val meta = listOfNotNull(
                olympiad.subject.takeIf { it.isNotBlank() },
                olympiad.stage?.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        OlympiadStatusPill(olympiad.status)
    }

    val dates = listOfNotNull(
        olympiad.startAt?.let { DateText.dayMonth(it) },
        olympiad.finishAt?.let { DateText.dayMonth(it) },
    ).distinct()
    if (dates.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        Text(
            text = dates.joinToString(" — "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    details.result?.let { result ->
        Spacer(Modifier.height(18.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            shape = RoundedCornerShape(18.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Результат",
                    style = MaterialTheme.typography.labelLarge,
                )
                val score = scoreText(result)
                if (score != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = score,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    result.reward?.takeIf { it.isNotBlank() }?.let {
                        Pill(
                            text = it,
                            container = MaterialTheme.colorScheme.tertiaryContainer,
                            content = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                    result.participation?.takeIf { it.isNotBlank() }?.let {
                        Pill(text = it)
                    }
                }
                if (result.passed != null && result.total != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Выполнено ${result.passed} из ${result.total} заданий",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                result.finishedAt?.let {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Завершено ${DateText.dayMonth(it)}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                result.portfolioInfo?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(text = it, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    if (!details.description.isNullOrBlank()) {
        Spacer(Modifier.height(18.dp))
        Text(
            text = "О программе",
            style = MaterialTheme.typography.labelLarge,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = details.description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    Spacer(Modifier.height(8.dp))
}

@Composable
fun OlympiadStatusPill(status: OlympiadStatus) {
    val text = when (status) {
        OlympiadStatus.Current -> "Идёт сейчас"
        OlympiadStatus.Upcoming -> "Скоро"
        OlympiadStatus.Completed -> "Завершена"
        OlympiadStatus.Unknown -> "Без даты"
    }
    val container = when (status) {
        OlympiadStatus.Current -> MaterialTheme.colorScheme.tertiaryContainer
        OlympiadStatus.Upcoming -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val content = when (status) {
        OlympiadStatus.Current -> MaterialTheme.colorScheme.onTertiaryContainer
        OlympiadStatus.Upcoming -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Pill(text = text, container = container, content = content)
}

private fun scoreText(result: OlympiadResult): String? {
    val mark = result.mark ?: return null
    return if (result.maxMark != null && result.maxMark > 0.0) {
        "${formatScore(mark)} / ${formatScore(result.maxMark)}"
    } else {
        formatScore(mark)
    }
}

private fun formatScore(value: Double): String =
    if (value == value.toLong().toDouble()) {
        value.toLong().toString()
    } else {
        String.format(Locale.US, "%.1f", value)
    }

@Composable
fun StatRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
