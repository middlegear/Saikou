package ani.saikou.download.ui

import androidx.compose.animation.*
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import ani.saikou.download.Download
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import ani.saikou.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
internal fun DownloadsScreen(
    books: List<Download>,
    onOpenBook: (Download) -> Unit,
    onDeleteBook: (Download) -> Unit,
    startManga: Boolean,
    animeItems: List<OfflineMediaItem>,
    mangaItems: List<OfflineMediaItem>,
    activeDownloads: List<ActiveDownloadItem>,
    onBackClick: () -> Unit,
    queueActions: @Composable (Set<String>) -> Unit,
    onMediaClick: (OfflineMediaItem) -> Unit,
    onTogglePause: (String) -> Unit,
    onCancelDownload: (String) -> Unit
) {
    var selectedTab by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(if (startManga) MediaTypeTab.MANGA else MediaTypeTab.ANIME) }
    var selectedFilter by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(DownloadFilter.DOWNLOADING) }

    val queue = activeDownloads.filter { it.tab == selectedTab }
    val (running, waiting) = queue.partition { it.active && !it.isPaused && !it.failed }
    val downloading = selectedFilter == DownloadFilter.DOWNLOADING
    val visible = if (downloading) running else waiting
    LaunchedEffect(selectedTab, running.isEmpty(), waiting.isEmpty()) {
        if (running.isEmpty() && waiting.isNotEmpty()) selectedFilter = DownloadFilter.QUEUED
        if (waiting.isEmpty()) selectedFilter = DownloadFilter.DOWNLOADING
    }
    val displayedLibrary = when (selectedTab) {
        MediaTypeTab.ANIME -> animeItems
        MediaTypeTab.MANGA -> mangaItems
        MediaTypeTab.NOVELS -> emptyList()
    }

    val motion = LocalDownloadMotion.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val gutter = if (maxWidth < 400.dp) 12.dp else 24.dp
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 108.dp),
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .safeDrawingPadding(),
            contentPadding = PaddingValues(start = gutter, end = gutter, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                DownloadsTopBar(onBackClick)
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                MediaTypeSwitcher(
                    selectedTab = selectedTab,
                    animeCount = animeItems.size,
                    novelCount = books.size.takeIf { it > 0 || activeDownloads.any { row -> row.tab == MediaTypeTab.NOVELS } || selectedTab == MediaTypeTab.NOVELS },
                    mangaCount = mangaItems.size,
                    onTabSelected = { selectedTab = it }
                )
            }

            if (queue.isNotEmpty()) item(key = "filters", span = { GridItemSpan(maxLineSpan) }) {
                DownloadFilterRow(
                    selectedFilter = selectedFilter,
                    downloadingCount = running.size,
                    queuedCount = waiting.size,
                    onFilterSelected = { selectedFilter = it }
                )
            }

            if (visible.size > 1) item(span = { GridItemSpan(maxLineSpan) }) {
                queueActions(visible.map { it.id }.toSet())
            }
            items(
                items = visible,
                key = { "active_${it.id}" },
                span = { GridItemSpan(maxLineSpan) }
            ) { download ->
                ActiveDownloadCard(
                    item = download,
                    onTogglePause = onTogglePause,
                    onCancel = onCancelDownload,
                    modifier = itemMotion(motion)
                )
            }
            if (queue.isNotEmpty() && visible.isEmpty()) {
                item(key = "emptyQueue", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        stringResource(if (downloading) R.string.downloads_no_running else R.string.downloads_no_waiting),
                        modifier = itemMotion(motion),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = .68f)
                    )
                }
            }
            item(key = "library", span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    stringResource(R.string.downloads_saved),
                    modifier = itemMotion(motion).padding(top = 12.dp),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            if (selectedTab == MediaTypeTab.NOVELS) {
                items(books, key = { it.id }, span = { GridItemSpan(maxLineSpan) }) { book ->
                    ListItem(
                        modifier = Modifier.clickable { onOpenBook(book) },
                        headlineContent = { Text(book.number) },
                        supportingContent = { Text(book.title) },
                        trailingContent = {
                            IconButton(onClick = { onDeleteBook(book) }) {
                                Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.delete))
                            }
                        }
                    )
                }
            } else if (displayedLibrary.isEmpty()) {
                item(key = "emptyLibrary", span = { GridItemSpan(maxLineSpan) }) {
                    AnimatedContent(
                        selectedTab,
                        modifier = itemMotion(motion),
                        transitionSpec = { motion.page(targetState == MediaTypeTab.MANGA) },
                        label = "Offline library hint"
                    ) { tab ->
                        val manga = tab == MediaTypeTab.MANGA
                        Column(Modifier.fillMaxWidth().padding(vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Rounded.OfflinePin, null, Modifier.size(48.dp),
                                tint = MaterialTheme.colorScheme.primary)
                            Text(
                                stringResource(if (manga) R.string.downloads_empty_manga else R.string.downloads_empty_anime),
                                Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelLarge,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                stringResource(if (manga) R.string.downloads_hint_manga else R.string.downloads_hint_anime),
                                Modifier.widthIn(max = 300.dp).padding(top = 6.dp),
                                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = .65f)
                            )
                        }
                    }
                }
            }
            items(
                items = displayedLibrary,
                key = { "lib_${selectedTab}_${it.id}" }
            ) { media ->
                Box(
                    modifier = itemMotion(motion).fillMaxWidth(),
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
