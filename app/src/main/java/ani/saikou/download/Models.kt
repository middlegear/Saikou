package ani.saikou.download

import androidx.compose.ui.graphics.Color

enum class MediaTypeTab { ANIME, MANGA }
enum class DownloadFilter { ALL, DOWNLOADING, COMPLETED }

data class ActiveDownloadItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val progress: Float,
    val thumbnailUrl: String,
    val isPaused: Boolean = false
)

data class OfflineMediaItem(
    val id: Int,
    val title: String,
    val progressText: String,
    val rating: String,
    val coverPath: String,
    val ratingColor: Color? = null,
    val isReleasing: Boolean = false
)