package ru.mesh.minimal.ui.screens

import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.json.JSONObject
import ru.mesh.minimal.BuildConfig
import ru.mesh.minimal.data.Child
import ru.mesh.minimal.data.LlmSettings
import ru.mesh.minimal.data.Session
import ru.mesh.minimal.data.ThemeMode
import ru.mesh.minimal.log.LogFiles
import ru.mesh.minimal.ui.AppState
import ru.mesh.minimal.ui.MainViewModel
import ru.mesh.minimal.ui.components.Pill
import ru.mesh.minimal.ui.theme.subjectColor
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    vm: MainViewModel,
    onBack: () -> Unit,
) {
    val appState by vm.appState.collectAsStateWithLifecycle()
    val themeMode by vm.themeMode.collectAsStateWithLifecycle()
    val llmSettings by vm.llmSettings.collectAsStateWithLifecycle()
    val cdzSessionFull by vm.cdzSessionFull.collectAsStateWithLifecycle()
    var llmKey by remember(llmSettings) { mutableStateOf(llmSettings.apiKey) }
    var llmBase by remember(llmSettings) { mutableStateOf(llmSettings.baseUrl) }
    var llmModel by remember(llmSettings) { mutableStateOf(llmSettings.model) }
    var llmKeyVisible by remember { mutableStateOf(false) }
    var logBytes by remember { mutableStateOf(LogFiles.sizeBytes()) }
    val session = (appState as? AppState.Ready)?.session
    val context = LocalContext.current
    val version = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "1.0"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 28.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 20.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Outlined.ArrowBack, contentDescription = "Назад")
            }
            Text(
                text = "Профиль",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f),
            )
        }

        session?.child?.let { child ->
            ChildCard(child)
        }

        if (session != null) {
            if (session.children.size > 1) {
                SectionHeader("Ученики")
                session.children.forEach { child ->
                    ChildSelectRow(
                        child = child,
                        selected = child.id == session.selectedChildId,
                        onClick = { vm.selectChild(child.id) },
                    )
                }
            }

            SectionHeader("Аккаунт")
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(20.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    AccountRow(
                        icon = Icons.Outlined.Person,
                        title = "Родитель",
                        value = session.parentName.ifBlank { "—" },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                    val tokenExpiry = remember(session.token) { tokenExpiry(session.token) }
                    AccountRow(
                        icon = if (session.isDemo) Icons.Outlined.Info else Icons.Outlined.Key,
                        title = if (session.isDemo) "Демо-режим" else "Токен",
                        value = when {
                            session.isDemo -> "Данные генерируются локально"
                            tokenExpiry != null -> "${maskToken(session.token)} · до $tokenExpiry"
                            else -> maskToken(session.token)
                        },
                    )

                    if (!session.isDemo && !cdzSessionFull) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 12.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )
                        AccountRow(
                            icon = Icons.Outlined.Language,
                            title = "Сессия сайта",
                            value = "Только токен — для ЦДЗ войдите через сайт МЭШ",
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { vm.requestWebLogin() },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                Icons.Outlined.Language,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Войти через сайт МЭШ")
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (!session.isDemo) {
                            OutlinedButton(
                                onClick = { vm.refreshProfile() },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    Icons.Outlined.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Обновить")
                            }
                        }
                        Button(
                            onClick = { vm.signOut() },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            ),
                        ) {
                            Icon(
                                Icons.Outlined.Logout,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Выйти")
                        }
                    }
                }
            }
        }

        SectionHeader("Помощник ИИ")
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(20.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Необязательно. Если указать ключ OpenAI-совместимого сервиса, " +
                        "в ЦДЗ появится кнопка «Спросить ИИ по заданию».",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = llmKey,
                    onValueChange = { llmKey = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("API-ключ") },
                    singleLine = true,
                    visualTransformation = if (llmKeyVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { llmKeyVisible = !llmKeyVisible }) {
                            Icon(
                                imageVector = if (llmKeyVisible) {
                                    Icons.Outlined.VisibilityOff
                                } else {
                                    Icons.Outlined.Visibility
                                },
                                contentDescription = "Показать ключ",
                            )
                        }
                    },
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = llmBase,
                    onValueChange = { llmBase = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Базовый URL") },
                    placeholder = { Text("https://api.openai.com/v1") },
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = llmModel,
                    onValueChange = { llmModel = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Модель") },
                    placeholder = { Text("gpt-4o-mini") },
                    singleLine = true,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            vm.setLlmSettings(LlmSettings(llmKey, llmBase, llmModel))
                            vm.showMessage("Настройки ИИ сохранены")
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Сохранить")
                    }
                    if (llmSettings.apiKey.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                llmKey = ""
                                vm.setLlmSettings(LlmSettings("", llmBase, llmModel))
                                vm.showMessage("Ключ ИИ удалён")
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Удалить ключ")
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Ключ хранится только на устройстве. Текст задания отправляется " +
                        "выбранному сервису лишь по нажатию кнопки в ЦДЗ.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        SectionHeader("Оформление")
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(20.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Тема приложения",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ThemeMode.entries.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = themeMode == mode,
                            onClick = { vm.setThemeMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
                            label = { Text(mode.label, maxLines = 1) },
                        )
                    }
                }
            }
        }

        SectionHeader("Логи")
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(20.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = if (BuildConfig.DEBUG) {
                        "Debug-сборка: логи уходят на локальный сервер в Wi-Fi и " +
                            "сохраняются на устройстве."
                    } else {
                        "Release-сборка: логи хранятся только на устройстве и никуда " +
                            "не отправляются автоматически."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Файл: ${formatLogSize(logBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            val ok = runCatching { LogFiles.share(context) }
                                .getOrDefault(false)
                            logBytes = LogFiles.sizeBytes()
                            vm.showMessage(
                                if (ok) {
                                    "Открыто меню «Поделиться»"
                                } else {
                                    "Не удалось открыть файл логов"
                                },
                            )
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            Icons.Outlined.Share,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Поделиться")
                    }
                    OutlinedButton(
                        onClick = {
                            LogFiles.clear()
                            logBytes = LogFiles.sizeBytes()
                            vm.showMessage("Логи очищены")
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Очистить")
                    }
                }
                if (BuildConfig.DEBUG) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Те же записи принимает tools/log_server.py на ноутбуке.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        SectionHeader("О приложении")
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(20.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(subjectColor("Информатика").copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "М",
                            style = MaterialTheme.typography.titleMedium,
                            color = subjectColor("Информатика"),
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("МЭШ Лайт", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Версия $version",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "Неофициальный клиент. Не связан с ДОНМ и school.mos.ru. " +
                        "Токен и данные хранятся только на этом устройстве.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.Info,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Данные: school.mos.ru",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.weight(1f))
                    if (session?.isDemo == true) {
                        Pill("Демо")
                    }
                }
            }
        }
    }
}

@Composable
private fun ChildCard(child: Child) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = RoundedCornerShape(24.dp),
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = child.name.trim().firstOrNull()?.uppercase() ?: "?",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = child.name,
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = listOf(child.className, child.schoolName)
                        .filter { it.isNotBlank() }
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun ChildSelectRow(
    child: Child,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 3.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = selected, onClick = onClick)
            Spacer(Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(child.name, style = MaterialTheme.typography.titleSmall)
                Text(
                    listOf(child.className, child.schoolName)
                        .filter { it.isNotBlank() }
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AccountRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    value: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(text = value, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun formatLogSize(bytes: Long): String = when {
    bytes <= 0L -> "пусто"
    bytes < 1024L -> "$bytes Б"
    bytes < 1024L * 1024L -> "${bytes / 1024L} КБ"
    else -> String.format(Locale.US, "%.1f МБ", bytes / (1024.0 * 1024.0))
}

private fun maskToken(token: String?): String {
    if (token.isNullOrBlank()) return "—"
    if (token.length <= 14) return "•".repeat(token.length)
    return token.take(6) + "…" + token.takeLast(4)
}

private fun tokenExpiry(token: String?): String? {
    if (token.isNullOrBlank()) return null
    val parts = token.split('.')
    if (parts.size < 2) return null
    return runCatching {
        val payload = parts[1].replace('-', '+').replace('_', '/')
        val padded = payload + "=".repeat((4 - payload.length % 4) % 4)
        val json = JSONObject(String(Base64.decode(padded, Base64.DEFAULT)))
        val exp = json.optLong("exp", 0L)
        if (exp <= 0L) return@runCatching null
        val date = LocalDate.ofInstant(Instant.ofEpochSecond(exp), ZoneId.systemDefault())
        date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale("ru", "RU")))
    }.getOrNull()
}
