package ru.mesh.minimal.ui.components

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import ru.mesh.minimal.data.Lesson
import ru.mesh.minimal.ui.LessonPhotoState
import ru.mesh.minimal.ui.LessonPhotoStatus

/**
 * Прикрепление фотографий выполненной работы именно к уроку.
 * Домашнее задание здесь не участвует: фото уходят в «работу ученика» урока.
 */
@Composable
fun LessonPhotoSection(
    lesson: Lesson,
    state: LessonPhotoState,
    onUpload: (List<Uri>) -> Unit,
    onReset: () -> Unit,
) {
    val context = LocalContext.current
    var pendingCameraUri by rememberSaveable { mutableStateOf<String?>(null) }
    var localError by rememberSaveable { mutableStateOf<String?>(null) }

    val gallery = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 8),
    ) { uris ->
        if (uris.isNotEmpty()) onUpload(uris)
    }

    val camera = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { success ->
        val uri = pendingCameraUri?.let(Uri::parse)
        pendingCameraUri = null
        if (success && uri != null) onUpload(listOf(uri))
    }

    val uploading = state.lessonId == lesson.id && state.status == LessonPhotoStatus.Uploading
    val enabled = lesson.scheduleItemId != null && !uploading

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Фото работы", style = MaterialTheme.typography.labelLarge)
            if (uploading) {
                Spacer(Modifier.width(10.dp))
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            if (lesson.scheduleItemId != null) {
                "Добавьте фото выполненной работы к этому уроку."
            } else {
                "Для этого урока фото пока недоступны."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    localError = null
                    onReset()
                    gallery.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                enabled = enabled,
            ) {
                Icon(
                    Icons.Outlined.PhotoLibrary,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Галерея")
            }
            OutlinedButton(
                onClick = {
                    localError = null
                    onReset()
                    val uri = runCatching { newCameraUri(context) }.getOrNull()
                    if (uri == null) {
                        localError = "Не удалось подготовить файл для камеры."
                        return@OutlinedButton
                    }
                    pendingCameraUri = uri.toString()
                    val launched = runCatching { camera.launch(uri) }.isSuccess
                    if (!launched) {
                        pendingCameraUri = null
                        localError = "Не удалось открыть камеру на этом устройстве."
                    }
                },
                enabled = enabled,
            ) {
                Icon(
                    Icons.Outlined.CameraAlt,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Камера")
            }
        }

        val message = when {
            localError != null -> localError
            state.lessonId != lesson.id || state.message.isBlank() -> null
            else -> state.message
        }
        if (message != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = when {
                    localError != null -> MaterialTheme.colorScheme.error
                    state.lessonId == lesson.id && state.status == LessonPhotoStatus.Error ->
                        MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.primary
                },
            )
        }
    }
}

private fun newCameraUri(context: Context): Uri {
    val folder = File(context.cacheDir, "lesson_photos").apply { mkdirs() }
    val file = File.createTempFile("lesson_", ".jpg", folder)
    return FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file,
    )
}
