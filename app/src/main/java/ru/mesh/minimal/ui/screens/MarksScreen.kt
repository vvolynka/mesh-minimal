package ru.mesh.minimal.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Grade
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.mesh.minimal.data.Child
import ru.mesh.minimal.data.Mark
import ru.mesh.minimal.data.SubjectSummary
import ru.mesh.minimal.ui.DateText
import ru.mesh.minimal.ui.MainViewModel
import ru.mesh.minimal.ui.MarksData
import ru.mesh.minimal.ui.UiState
import ru.mesh.minimal.ui.components.AvatarButton
import ru.mesh.minimal.ui.components.EmptyPane
import ru.mesh.minimal.ui.components.ErrorPane
import ru.mesh.minimal.ui.components.GradeBadge
import ru.mesh.minimal.ui.components.LoadingPane
import ru.mesh.minimal.ui.components.MarkDetailSheet
import ru.mesh.minimal.ui.components.Pill
import ru.mesh.minimal.ui.components.RefreshButton
import ru.mesh.minimal.ui.components.ScreenTitle
import ru.mesh.minimal.ui.components.plural
import ru.mesh.minimal.ui.theme.subjectColor
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MarksScreen(
    vm: MainViewModel,
    child: Child?,
    onProfile: () -> Unit,
) {
    val state by vm.marksState.collectAsStateWithLifecycle()
    var expanded by remember { mutableStateOf(setOf<String>()) }
    var selectedMark by remember { mutableStateOf<Mark?>(null) }

    LaunchedEffect(Unit) { vm.loadMarks() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            ScreenTitle(
                title = "Оценки",
                subtitle = child?.let { "${it.firstName} · ${it.className}" } ?: "Нет профиля ученика",
                actions = {
                    RefreshButton { vm.loadMarks(force = true) }
                    AvatarButton(child?.name ?: "?", onProfile)
                },
            )
        }

        when (val current = state) {
            UiState.Loading -> item { LoadingPane() }
            is UiState.Error -> item {
                ErrorPane(current.message, onRetry = { vm.loadMarks(force = true) })
            }

            is UiState.Data -> {
                val data = current.value
                if (data.subjects.isEmpty() && data.recent.isEmpty()) {
                    item {
                        EmptyPane(
                            icon = Icons.Outlined.Grade,
                            title = "Оценок пока нет",
                            text = "Как только учитель выставит оценку, она появится здесь.",
                        )
                    }
                } else {
                    item { MarksSummary(data) }
                    item {
                        Text(
                            text = "По предметам",
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(data.subjects, key = { it.id }) { subject ->
                        val isExpanded = subject.id in expanded
                        SubjectCard(
                            subject = subject,
                            expanded = isExpanded,
                            onToggle = {
                                expanded = if (isExpanded) expanded - subject.id else expanded + subject.id
                            },
                            onMarkClick = { selectedMark = it },
                        )
                    }
                }
            }
        }
    }

    selectedMark?.let {
        MarkDetailSheet(mark = it, onDismiss = { selectedMark = null })
    }
}

@Composable
private fun MarksSummary(data: MarksData) {
    val numbers = data.recent.mapNotNull { it.value.toDoubleOrNull() }
    val average = if (numbers.isEmpty()) null else numbers.average()
    val subjectsWithMarks = data.subjects.count { it.marks.isNotEmpty() }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Средний балл",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = average?.let { formatAverage(it) } ?: "—",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${plural(numbers.size, "оценка", "оценки", "оценок")} · ${plural(subjectsWithMarks, "предмет", "предмета", "предметов")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Grade,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(30.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubjectCard(
    subject: SubjectSummary,
    expanded: Boolean,
    onToggle: () -> Unit,
    onMarkClick: (Mark) -> Unit,
) {
    val accent = subjectColor(subject.name)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = subject.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                    )
                    Text(
                        text = plural(subject.marks.size, "оценка", "оценки", "оценок"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = subject.average?.let { formatAverage(it) } ?: "—",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "средний",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "Свернуть" else "Развернуть",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }

            if (expanded) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )
                Column(modifier = Modifier.padding(14.dp)) {
                    if (subject.marks.isEmpty()) {
                        Text(
                            text = "Оценок по предмету пока нет.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            subject.marks.forEach { mark ->
                                MarkCell(mark = mark, onClick = { onMarkClick(mark) })
                            }
                        }
                    }

                    val chips = buildList {
                        subject.yearMark?.let { add("Итог: $it") }
                        subject.periods
                            .filter { !it.value.isNullOrBlank() }
                            .forEach { add("${it.title}: ${it.value}") }
                    }
                    if (chips.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            chips.forEach { chip ->
                                Pill(text = chip)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkCell(mark: Mark, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GradeBadge(mark.value, small = true)
        Spacer(Modifier.height(3.dp))
        Text(
            text = DateText.dayMonth(mark.date).replace(" ", "\u00A0"),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun formatAverage(value: Double): String =
    String.format(Locale("ru", "RU"), "%.1f", value)
