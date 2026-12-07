package ru.mesh.minimal.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assignment
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.mesh.minimal.data.CdzMaterial
import ru.mesh.minimal.data.CdzResult
import ru.mesh.minimal.data.Child
import ru.mesh.minimal.data.Homework
import ru.mesh.minimal.data.HomeworkAttachment
import ru.mesh.minimal.ui.DateText
import ru.mesh.minimal.ui.MainViewModel
import ru.mesh.minimal.ui.UiState
import ru.mesh.minimal.ui.components.AvatarButton
import ru.mesh.minimal.ui.components.EmptyPane
import ru.mesh.minimal.ui.components.ErrorPane
import ru.mesh.minimal.ui.components.LoadingPane
import ru.mesh.minimal.ui.components.Pill
import ru.mesh.minimal.ui.components.RefreshButton
import ru.mesh.minimal.ui.components.ScreenTitle
import ru.mesh.minimal.ui.components.WeekNavigator
import ru.mesh.minimal.ui.components.plural
import ru.mesh.minimal.ui.theme.subjectColor
import java.time.LocalDate

private enum class HomeworkFilter(val title: String) {
    All("Все"),
    Todo("Невыполненные"),
    Done("Выполненные"),
}

@Composable
fun HomeworkScreen(
    vm: MainViewModel,
    child: Child?,
    onProfile: () -> Unit,
) {
    val monday by vm.homeworkWeekStart.collectAsStateWithLifecycle()
    val state by vm.homeworkState.collectAsStateWithLifecycle()
    val cdzResults by vm.cdzResults.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf(HomeworkFilter.All) }
    val today = remember { LocalDate.now() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            ScreenTitle(
                title = "Задания",
                subtitle = child?.let { "${it.firstName} · ${it.className}" } ?: "Нет профиля ученика",
                actions = {
                    RefreshButton { vm.loadHomeworks(force = true) }
                    AvatarButton(child?.name ?: "?", onProfile)
                },
            )
        }
        item {
            WeekNavigator(
                monday = monday,
                onPrevious = { vm.shiftHomeworkWeek(-1) },
                onNext = { vm.shiftHomeworkWeek(1) },
            )
        }

        when (val current = state) {
            UiState.Loading -> item { LoadingPane() }
            is UiState.Error -> item {
                ErrorPane(current.message, onRetry = { vm.loadHomeworks(force = true) })
            }

            is UiState.Data -> {
                val all = current.value
                val done = all.count { it.isDone }
                if (all.isEmpty()) {
                    item {
                        EmptyPane(
                            icon = Icons.Outlined.Assignment,
                            title = "Заданий нет",
                            text = "На этой неделе домашних заданий не задали.",
                        )
                    }
                } else {
                    item {
                        HomeworkProgress(done = done, total = all.size)
                    }
                    item {
                        Row(
                            modifier = Modifier.padding(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HomeworkFilter.entries.forEach { option ->
                                FilterChip(
                                    selected = filter == option,
                                    onClick = { filter = option },
                                    label = { Text(option.title) },
                                )
                            }
                        }
                    }

                    val filtered = when (filter) {
                        HomeworkFilter.All -> all
                        HomeworkFilter.Todo -> all.filter { !it.isDone }
                        HomeworkFilter.Done -> all.filter { it.isDone }
                    }

                    if (filtered.isEmpty()) {
                        item {
                            EmptyPane(
                                icon = Icons.Outlined.Assignment,
                                title = "Здесь пусто",
                                text = "В этой категории заданий нет.",
                            )
                        }
                    } else {
                        filtered.groupBy { it.date }.toSortedMap().forEach { (date, homeworks) ->
                            item(key = "header-$date") {
                                HomeworkDayHeader(date = date, count = homeworks.size)
                            }
                            items(homeworks, key = { it.id }) { homework ->
                                HomeworkRow(
                                    homework = homework,
                                    overdue = !homework.isDone && homework.date.isBefore(today),
                                    cdzResults = cdzResults,
                                    onToggle = { vm.toggleHomework(homework) },
                                    onAttachment = { vm.openAttachment(it) },
                                    onCdz = { material -> vm.openCdz(homework, material) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeworkProgress(done: Int, total: Int) {
    val fraction = if (total == 0) 0f else done.toFloat() / total
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Выполнено",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "$done из $total",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp),
            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
    }
}

@Composable
private fun HomeworkDayHeader(date: LocalDate, count: Int) {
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
        )
        Text(
            text = plural(count, "задание", "задания", "заданий"),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HomeworkRow(
    homework: Homework,
    overdue: Boolean,
    cdzResults: Map<String, CdzResult>,
    onToggle: () -> Unit,
    onAttachment: (HomeworkAttachment) -> Unit,
    onCdz: (CdzMaterial) -> Unit,
) {
    Surface(
        onClick = onToggle,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Checkbox(
                checked = homework.isDone,
                onCheckedChange = null,
                modifier = Modifier.padding(top = 2.dp),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 8.dp, end = 12.dp, bottom = 8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    androidx.compose.foundation.layout.Box(
                        Modifier
                            .width(6.dp)
                            .height(6.dp)
                            .background(
                                subjectColor(homework.subject),
                                RoundedCornerShape(3.dp),
                            )
                    )
                    Text(
                        text = homework.subject,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall,
                        color = if (homework.isDone) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        textDecoration = if (homework.isDone) TextDecoration.LineThrough else null,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (overdue) {
                        Pill(
                            text = "Просрочено",
                            container = MaterialTheme.colorScheme.errorContainer,
                            content = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
                if (homework.description.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = homework.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (homework.isDone) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        textDecoration = if (homework.isDone) {
                            TextDecoration.LineThrough
                        } else {
                            null
                        },
                    )
                }
                if (homework.materials.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = homework.materials.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (homework.cdzMaterials.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        homework.cdzMaterials.forEach { material ->
                            val result = cdzResults["${homework.homeworkEntryId}:${material.uuid}"]
                            HomeworkActionRow(
                                icon = Icons.Outlined.Quiz,
                                title = material.title.ifBlank { "Цифровое задание" },
                                subtitle = listOfNotNull(material.typeName, material.partner)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · ")
                                    .ifBlank { "Цифровое задание" },
                                status = result?.let(::cdzStatus),
                                statusTone = result?.let(::cdzStatusTone),
                                onClick = { onCdz(material) },
                            )
                        }
                    }
                }
                if (homework.attachments.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        homework.attachments.forEach { attachment ->
                            HomeworkActionRow(
                                icon = Icons.Outlined.AttachFile,
                                title = attachment.name.ifBlank { "Вложение" },
                                subtitle = "Открыть вложение",
                                onClick = { onAttachment(attachment) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeworkActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    status: String? = null,
    statusTone: CdzTone? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.colorScheme.surfaceContainerHigh,
                RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!status.isNullOrBlank()) {
            val (container, content) = when (statusTone) {
                CdzTone.Done -> MaterialTheme.colorScheme.secondaryContainer to
                    MaterialTheme.colorScheme.onSecondaryContainer

                CdzTone.Progress -> MaterialTheme.colorScheme.tertiaryContainer to
                    MaterialTheme.colorScheme.onTertiaryContainer

                CdzTone.New, null -> MaterialTheme.colorScheme.surfaceContainerHighest to
                    MaterialTheme.colorScheme.onSurfaceVariant
            }
            Pill(text = status, container = container, content = content)
            Spacer(Modifier.width(4.dp))
        }
        Icon(
            Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

private enum class CdzTone { New, Progress, Done }

private fun cdzStatus(result: CdzResult): String? = when {
    result.done -> {
        val score = result.score
        val maxScore = result.maxScore
        when {
            result.mark != null -> "Оценка ${result.mark}"
            score != null && maxScore != null && maxScore > 0 ->
                "${trimNumber(score)}/${trimNumber(maxScore)}"

            score != null -> trimNumber(score)
            else -> "Выполнено"
        }
    }

    result.isInProgress -> "В процессе"
    else -> "Не начато"
}

private fun cdzStatusTone(result: CdzResult): CdzTone = when {
    result.done -> CdzTone.Done
    result.isInProgress -> CdzTone.Progress
    else -> CdzTone.New
}

private fun trimNumber(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString() else "%.1f".format(value)
