package ru.mesh.minimal.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.mesh.minimal.data.Child
import ru.mesh.minimal.data.Diagnostic
import ru.mesh.minimal.data.Olympiad
import ru.mesh.minimal.data.PortfolioData
import ru.mesh.minimal.data.PortfolioEvent
import ru.mesh.minimal.data.PortfolioReward
import ru.mesh.minimal.ui.DateText
import ru.mesh.minimal.ui.MainViewModel
import ru.mesh.minimal.ui.UiState
import ru.mesh.minimal.ui.components.AvatarButton
import ru.mesh.minimal.ui.components.EmptyPane
import ru.mesh.minimal.ui.components.ErrorPane
import ru.mesh.minimal.ui.components.GradeBadge
import ru.mesh.minimal.ui.components.LoadingPane
import ru.mesh.minimal.ui.components.OlympiadDetailSheet
import ru.mesh.minimal.ui.components.OlympiadStatusPill
import ru.mesh.minimal.ui.components.Pill
import ru.mesh.minimal.ui.components.RefreshButton
import ru.mesh.minimal.ui.components.ScreenTitle
import ru.mesh.minimal.ui.components.plural
import ru.mesh.minimal.ui.components.pluralWord
import java.time.LocalDate
import java.util.Locale

private val sections = listOf("Олимпиады", "Достижения", "Диагностики")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PortfolioScreen(
    vm: MainViewModel,
    child: Child?,
    onProfile: () -> Unit,
) {
    val olympiads by vm.olympiadsState.collectAsStateWithLifecycle()
    val mine by vm.olympiadScopeMine.collectAsStateWithLifecycle()
    val portfolio by vm.portfolioState.collectAsStateWithLifecycle()
    val olympiadDetail by vm.olympiadDetail.collectAsStateWithLifecycle()

    var section by rememberSaveable { mutableStateOf(0) }
    val listState = rememberLazyListState()

    LaunchedEffect(section) {
        listState.scrollToItem(0)
    }

    LaunchedEffect(child?.id) {
        vm.loadOlympiads()
        vm.loadPortfolio()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            ScreenTitle(
                title = "Портфолио",
                subtitle = child?.let { "${it.firstName} · ${it.className}" }
                    ?: "Нет профиля ученика",
                actions = {
                    RefreshButton {
                        if (section == 0) vm.loadOlympiads(force = true)
                        else vm.loadPortfolio(force = true)
                    }
                    AvatarButton(child?.name ?: "?", onProfile)
                },
            )
        }

        item {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            ) {
                sections.forEachIndexed { index, title ->
                    SegmentedButton(
                        selected = section == index,
                        onClick = { section = index },
                        shape = SegmentedButtonDefaults.itemShape(index, sections.size),
                        label = {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                            )
                        },
                    )
                }
            }
        }

        when (section) {
            0 -> olympiadSection(vm, olympiads, mine)
            1 -> achievementSection(vm, portfolio)
            else -> diagnosticSection(vm, portfolio)
        }
    }

    olympiadDetail?.let { state ->
        OlympiadDetailSheet(
            state = state,
            onRetry = { vm.retryOlympiadDetail() },
            onDismiss = { vm.dismissOlympiadDetail() },
        )
    }
}

// -------------------------------------------------------------- олимпиады --

private fun androidx.compose.foundation.lazy.LazyListScope.olympiadSection(
    vm: MainViewModel,
    state: UiState<List<Olympiad>>,
    mine: Boolean,
) {
    item {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = mine,
                onClick = { vm.setOlympiadScope(true) },
                label = { Text("Мои") },
            )
            FilterChip(
                selected = !mine,
                onClick = { vm.setOlympiadScope(false) },
                label = { Text("Все") },
            )
        }
    }

    when (state) {
        UiState.Loading -> item { LoadingPane() }
        is UiState.Error -> item {
            ErrorPane(state.message, onRetry = { vm.loadOlympiads(force = true) })
        }

        is UiState.Data -> {
            val items = state.value
            if (items.isEmpty()) {
                item {
                    EmptyPane(
                        icon = Icons.Outlined.EmojiEvents,
                        title = if (mine) "Вы пока не участвуете" else "Олимпиад нет",
                        text = if (mine) {
                            "Здесь появятся олимпиады, в которых вы участвуете. " +
                                "Откройте вкладку «Все», чтобы найти новые."
                        } else {
                            "Не удалось найти олимпиады за доступный период."
                        },
                    )
                }
            } else {
                item {
                    Text(
                        text = plural(items.size, "олимпиада", "олимпиады", "олимпиад"),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(items, key = { it.id }) { olympiad ->
                    OlympiadCard(olympiad = olympiad, onClick = { vm.loadOlympiadDetail(olympiad) })
                }
            }
        }
    }
}

@Composable
private fun OlympiadCard(olympiad: Olympiad, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        text = olympiad.name,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(8.dp))
                    OlympiadStatusPill(olympiad.status)
                }
                val meta = listOfNotNull(
                    olympiad.subject.takeIf { it.isNotBlank() },
                    olympiad.stage?.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                if (meta.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val dates = dateRange(olympiad.startAt, olympiad.finishAt)
                if (dates.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = dates,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (olympiad.recommended) {
                    Spacer(Modifier.height(6.dp))
                    Pill(text = "Рекомендована")
                }
            }
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

// ------------------------------------------------------------- достижения --

@OptIn(ExperimentalLayoutApi::class)
private fun androidx.compose.foundation.lazy.LazyListScope.achievementSection(
    vm: MainViewModel,
    state: UiState<PortfolioData>,
) {
    when (state) {
        UiState.Loading -> item { LoadingPane() }
        is UiState.Error -> item {
            ErrorPane(state.message, onRetry = { vm.loadPortfolio(force = true) })
        }

        is UiState.Data -> {
            val data = state.value
            if (data.events.isEmpty() && data.rewards.isEmpty()) {
                item {
                    EmptyPane(
                        icon = Icons.Outlined.WorkspacePremium,
                        title = "Достижений пока нет",
                        text = "Здесь появятся награды, олимпиады и конкурсы из портфолио МЭШ.",
                    )
                }
            } else {
                item { PortfolioSummary(data) }

                if (data.rewards.isNotEmpty()) {
                    item { SectionLabel("Награды") }
                    items(data.rewards, key = { "reward-${it.id}" }) { reward ->
                        RewardCard(reward)
                    }
                }

                if (data.events.isNotEmpty()) {
                    item { SectionLabel("Олимпиады и конкурсы") }
                    items(data.events, key = { "event-${it.id}" }) { event ->
                        EventCard(event)
                    }
                }
            }
        }
    }
}

@Composable
private fun PortfolioSummary(data: PortfolioData) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
    ) {
        Row(
            modifier = Modifier.padding(vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SummaryCell(
                value = data.rewards.size,
                label = pluralWord(data.rewards.size, "награда", "награды", "наград"),
                modifier = Modifier.weight(1f),
            )
            SummaryDivider()
            SummaryCell(
                value = data.events.size,
                label = pluralWord(data.events.size, "событие", "события", "событий"),
                modifier = Modifier.weight(1f),
            )
            SummaryDivider()
            SummaryCell(
                value = data.diagnostics.size,
                label = pluralWord(data.diagnostics.size, "диагностика", "диагностики", "диагностик"),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SummaryCell(value: Int, label: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SummaryDivider() {
    Box(
        Modifier
            .width(1.dp)
            .height(28.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    )
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 2.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun RewardCard(reward: PortfolioReward) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.tertiaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.WorkspacePremium,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = reward.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!reward.meta.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = reward.meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                if (!reward.reward.isNullOrBlank()) {
                    Pill(
                        text = reward.reward,
                        container = MaterialTheme.colorScheme.tertiaryContainer,
                        content = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
                reward.date?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = DateText.dayMonth(it),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EventCard(event: PortfolioEvent) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = event.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = listOfNotNull(
                event.subject?.takeIf { it.isNotBlank() },
                event.stage?.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                event.result?.takeIf { it.isNotBlank() }?.let { ResultPill(it) }
                event.status
                    ?.takeIf { it.isNotBlank() && !it.equals(event.result, ignoreCase = true) }
                    ?.let { Pill(text = it) }
                event.date?.let {
                    Pill(text = DateText.dayMonth(it))
                }
            }
        }
    }
}

@Composable
private fun ResultPill(text: String) {
    val winning = text.contains("Победител", ignoreCase = true) ||
        text.contains("Приз", ignoreCase = true) ||
        text.contains("Финалист", ignoreCase = true)
    Pill(
        text = text,
        container = if (winning) {
            MaterialTheme.colorScheme.tertiaryContainer
        } else {
            MaterialTheme.colorScheme.secondaryContainer
        },
        content = if (winning) {
            MaterialTheme.colorScheme.onTertiaryContainer
        } else {
            MaterialTheme.colorScheme.onSecondaryContainer
        },
    )
}

// ------------------------------------------------------------- диагностики --

private fun androidx.compose.foundation.lazy.LazyListScope.diagnosticSection(
    vm: MainViewModel,
    state: UiState<PortfolioData>,
) {
    when (state) {
        UiState.Loading -> item { LoadingPane() }
        is UiState.Error -> item {
            ErrorPane(state.message, onRetry = { vm.loadPortfolio(force = true) })
        }

        is UiState.Data -> {
            val diagnostics = state.value.diagnostics
            if (diagnostics.isEmpty()) {
                item {
                    EmptyPane(
                        icon = Icons.Outlined.QueryStats,
                        title = "Диагностик пока нет",
                        text = "Результаты независимых диагностик появятся здесь после публикации в МЭШ.",
                    )
                }
            } else {
                val best = diagnostics
                    .mapNotNull { diagnostic -> diagnostic.percent?.let { diagnostic to it } }
                    .maxByOrNull { it.second }
                best?.let { (diagnostic, percent) ->
                    item {
                        BestDiagnosticCard(
                            subject = diagnostic.subject,
                            percent = percent,
                            total = diagnostics.size,
                        )
                    }
                }

                diagnostics
                    .groupBy { it.year ?: "Без учебного года" }
                    .entries
                    .sortedByDescending { it.key }
                    .forEach { (year, group) ->
                        item(key = "year-$year") { SectionLabel(year) }
                        items(group, key = { "diag-${it.id}" }) { diagnostic ->
                            DiagnosticCard(diagnostic)
                        }
                    }
            }
        }
    }
}

@Composable
private fun BestDiagnosticCard(subject: String, percent: Double, total: Int) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = RoundedCornerShape(20.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Лучший результат", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = formatPercent(percent),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = subject,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Text(
                text = plural(total, "диагностика", "диагностики", "диагностик"),
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiagnosticCard(diagnostic: Diagnostic) {
    val uriHandler = LocalUriHandler.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = diagnostic.subject,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = listOfNotNull(
                        diagnostic.name?.takeIf { it.isNotBlank() },
                        diagnostic.date?.let { DateText.dayMonth(it) },
                    ).joinToString(" · ")
                    if (subtitle.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                diagnostic.mark?.let {
                    GradeBadge(it, small = true)
                    Spacer(Modifier.width(8.dp))
                }
                diagnostic.percent?.let {
                    Text(
                        text = formatPercent(it),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            diagnostic.percent?.let { percent ->
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { (percent / 100.0).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp),
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
            }

            if (!diagnostic.level.isNullOrBlank() || !diagnostic.note.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    diagnostic.level?.takeIf { it.isNotBlank() }?.let { Pill(text = it) }
                    diagnostic.note?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            diagnostic.url?.takeIf { it.isNotBlank() }?.let { url ->
                Spacer(Modifier.height(2.dp))
                TextButton(
                    onClick = { runCatching { uriHandler.openUri(url) } },
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Открыть результат")
                }
            }
        }
    }
}

private fun dateRange(start: LocalDate?, finish: LocalDate?): String = when {
    start != null && finish != null && start != finish ->
        "${DateText.dayMonth(start)} — ${DateText.dayMonth(finish)}"

    start != null -> DateText.dayMonth(start)
    finish != null -> DateText.dayMonth(finish)
    else -> ""
}

private fun formatPercent(value: Double): String =
    if (value == value.toLong().toDouble()) {
        "${value.toLong()}%"
    } else {
        String.format(Locale.US, "%.1f%%", value)
    }
