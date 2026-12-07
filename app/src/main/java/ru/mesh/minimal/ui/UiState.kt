package ru.mesh.minimal.ui

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Data<T>(val value: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface AppState {
    data object Booting : AppState
    data class Login(val error: String? = null) : AppState
    data class Ready(val session: ru.mesh.minimal.data.Session) : AppState
}

data class MarksData(
    val subjects: List<ru.mesh.minimal.data.SubjectSummary>,
    val recent: List<ru.mesh.minimal.data.Mark>,
    val from: java.time.LocalDate,
    val to: java.time.LocalDate,
)

enum class LessonPhotoStatus { Idle, Uploading, Success, Error }

data class LessonPhotoState(
    val lessonId: String? = null,
    val status: LessonPhotoStatus = LessonPhotoStatus.Idle,
    val message: String = "",
)

sealed interface AttachmentViewState {
    data object Idle : AttachmentViewState
    data class Loading(val name: String) : AttachmentViewState
    data class Ready(
        val name: String,
        val url: String,
        val mimeType: String,
        val bytes: ByteArray,
    ) : AttachmentViewState {
        override fun equals(other: Any?): Boolean =
            other is Ready && name == other.name && url == other.url &&
                mimeType == other.mimeType && bytes.contentEquals(other.bytes)

        override fun hashCode(): Int {
            var result = name.hashCode()
            result = 31 * result + url.hashCode()
            result = 31 * result + mimeType.hashCode()
            result = 31 * result + bytes.contentHashCode()
            return result
        }
    }

    data class Error(val message: String) : AttachmentViewState
}

sealed interface CdzViewState {
    data object Idle : CdzViewState
    data class Loading(val title: String) : CdzViewState
    data class Ready(val title: String, val url: String) : CdzViewState
    data class Error(val message: String) : CdzViewState
}

sealed interface LlmState {
    data object Idle : LlmState
    data object Loading : LlmState
    data class Ready(val text: String) : LlmState
    data class Error(val message: String) : LlmState
}
