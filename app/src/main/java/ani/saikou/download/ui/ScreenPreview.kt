package ani.saikou.download.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import ani.saikou.compose.SaikouTheme
import ani.saikou.download.ActiveDownloadItem
import ani.saikou.download.OfflineMediaItem

private val sampleActiveDownloads = listOf(
    ActiveDownloadItem(
        id = "dl_14",
        title = "Frieren: Beyond Journey's End",
        subtitle = "Episode 14 • 1080p • 245 MB / 380 MB (3.2 MB/s)",
        progress = 0.64f,
        thumbnailUrl = "",
        isPaused = false
    )
)

private val sampleAnimeLibrary = listOf(
    OfflineMediaItem(
        id = 154587,
        title = "Frieren: Beyond Journey's End",
        progressText = "12 / 12 Ep • 2.4 GB",
        rating = "9.0",
        coverPath = "",

    ),
    OfflineMediaItem(
        id = 145064,
        title = "Jujutsu Kaisen S2",
        progressText = "3 / 3 Ep • 1.1 GB",
        rating = "8.8",
        coverPath = "",

    ),
    OfflineMediaItem(
        id = 127230,
        title = "Chainsaw Man",
        progressText = "12 / 12 Ep • 3.5 GB",
        rating = "8.6",
        coverPath = "",

    ),
    OfflineMediaItem(
        id = 140439,
        title = "Mob Psycho 100 III",
        progressText = "6 / 6 Ep • 1.8 GB",
        rating = "8.7",
        coverPath = "",

    ),
    OfflineMediaItem(
        id = 150672,
        title = "Oshi no Ko",
        progressText = "11 / 11 Ep • 2.1 GB",
        rating = "8.5",
        coverPath = "",

    ),
    OfflineMediaItem(
        id = 155563,
        title = "Demon Slayer: SVA",
        progressText = "11 / 11 Ep • 2.3 GB",
        rating = "8.4",
        coverPath = "",

    )
)

private val sampleMangaLibrary = listOf(
    OfflineMediaItem(
        id = 154587,
        title = "Frieren: Beyond Journey's End",
        progressText = "12 / 12 Ep • 2.4 GB",
        rating = "9.0",
        coverPath = "",
        ratingColor = null,
        isReleasing = true
    ),
    OfflineMediaItem(
        id = 105152,
        title = "Chainsaw Man",
        progressText = "15 Ch • 310 MB",
        rating = "8.7",
        coverPath = "",

    ),
    OfflineMediaItem(
        id = 101517,
        title = "Jujutsu Kaisen",
        progressText = "24 Ch • 520 MB",
        rating = "8.5",
        coverPath = "",
        isReleasing = true

    )
)

@Preview(
    name = "Downloads - AMOLED Dark",
    showBackground = true,
    backgroundColor = 0xFF000000
)
@Composable
private fun DownloadsScreenDarkPreview() {
    SaikouTheme(forceDarkTheme = true) {
        DownloadsScreen(
            animeItems = sampleAnimeLibrary,
            mangaItems = sampleMangaLibrary,
            activeDownloads = sampleActiveDownloads,
            onBackClick = {},
            onMediaClick = {},
            onTogglePause = {},
            onCancelDownload = {}
        )
    }
}

@Preview(
    name = "Downloads - Light",
    showBackground = true,
    backgroundColor = 0xFFEEEEEE
)
@Composable
private fun DownloadsScreenLightPreview() {
    SaikouTheme(forceDarkTheme = false) {
        DownloadsScreen(
            animeItems = sampleAnimeLibrary,
            mangaItems = sampleMangaLibrary,
            activeDownloads = sampleActiveDownloads,
            onBackClick = {},
            onMediaClick = {},
            onTogglePause = {},
            onCancelDownload = {}
        )
    }
}