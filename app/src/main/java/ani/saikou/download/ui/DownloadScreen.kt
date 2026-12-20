package ani.saikou.download.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.saikou.download.ActiveDownloadItem
import ani.saikou.download.DownloadFilter
import ani.saikou.download.MediaTypeTab
import ani.saikou.download.OfflineMediaItem
import ani.saikou.download.ui.components.ActiveDownloadCard
import ani.saikou.download.ui.components.DownloadFilterRow
import ani.saikou.download.ui.components.DownloadsTopBar
import ani.saikou.download.ui.components.MediaTypeSwitcher
import ani.saikou.download.ui.components.OfflineCard

@Composable
fun DownloadsScreen(
    animeItems: List<OfflineMediaItem>,
    mangaItems: List<OfflineMediaItem>,
    activeDownloads: List<ActiveDownloadItem>,
    onBackClick: () -> Unit,
    onMediaClick: (OfflineMediaItem) -> Unit,
    onTogglePause: (String) -> Unit,
    onCancelDownload: (String) -> Unit
) {
    var selectedTab by remember { mutableStateOf(MediaTypeTab.ANIME) }
    var selectedFilter by remember { mutableStateOf(DownloadFilter.ALL) }

    val displayedLibrary = when (selectedTab) {
        MediaTypeTab.ANIME -> animeItems
        MediaTypeTab.MANGA -> mangaItems
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            DownloadsTopBar(
                onBackClick = onBackClick,
                modifier = Modifier.statusBarsPadding()
            )
        }
    ) { innerPadding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 108.dp),
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                MediaTypeSwitcher(
                    selectedTab = selectedTab,
                    animeCount = animeItems.size,
                    mangaCount = mangaItems.size,
                    onTabSelected = { selectedTab = it }
                )
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                DownloadFilterRow(
                    selectedFilter = selectedFilter,
                    downloadingCount = activeDownloads.size,
                    onFilterSelected = { selectedFilter = it }
                )
            }

            if (activeDownloads.isNotEmpty() && selectedFilter != DownloadFilter.COMPLETED) {
                items(
                    items = activeDownloads,
                    key = { "active_${it.id}" },
                    span = { GridItemSpan(maxLineSpan) }
                ) { download ->
                    ActiveDownloadCard(
                        item = download,
                        onTogglePause = onTogglePause,
                        onCancel = onCancelDownload
                    )
                }
            }

            if (selectedFilter != DownloadFilter.DOWNLOADING) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = "OFFLINE LIBRARY",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        ),
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                        modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp)
                    )
                }

                items(
                    items = displayedLibrary,
                    key = { "lib_${selectedTab}_${it.id}" }
                ) { media ->
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        OfflineCard(
                            item = media,
                            onClick = onMediaClick
                        )
                    }
                }
            }
        }
    }
}