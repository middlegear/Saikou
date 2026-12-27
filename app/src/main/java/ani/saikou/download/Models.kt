package ani.saikou.download

enum class MediaTypeTab { ANIME, MANGA, NOVELS }
enum class DownloadFilter { DOWNLOADING, QUEUED }

data class ActiveDownloadItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val progress: Float,
    val thumbnailUrl: String,
    val isPaused: Boolean = false,
    val failed: Boolean = false,
    val active: Boolean = false,
    val tab: MediaTypeTab = MediaTypeTab.ANIME
)

data class OfflineMediaItem(
    val id: Int,
    val title: String,
    val savedCount: Int,
    val rating: String,
    val coverPath: String,
    val isReleasing: Boolean = false,
    val manga: Boolean = false
)
