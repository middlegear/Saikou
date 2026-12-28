package ani.saikou.download.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ani.saikou.R
import ani.saikou.download.DownloadGroup
import ani.saikou.download.Download
import ani.saikou.download.DownloadFilter
import ani.saikou.download.MediaTypeTab
import ani.saikou.download.OfflineMediaItem
import ani.saikou.download.ui.components.ActiveDownloadCard
import ani.saikou.download.ui.components.DownloadFilterRow
import ani.saikou.download.ui.components.DownloadsTopBar
import ani.saikou.download.ui.components.MediaTypeSwitcher
import ani.saikou.download.ui.components.OfflineBookCard
import ani.saikou.download.ui.components.OfflineCard
import ani.saikou.download.ui.components.downloadMutedTextColor

@Composable
internal fun DownloadsScreen(
    books: List<Download>,
    sizes: Map<String, String>,
    onOpenBook: (Download) -> Unit,
    onDeleteBook: (Download) -> Unit,
    startTab: MediaTypeTab,
    startQueued: Boolean,
    animeItems: List<OfflineMediaItem>,
    mangaItems: List<OfflineMediaItem>,
    activeDownloads: Map<Pair<MediaTypeTab, Boolean>, DownloadGroup>,
    librarySubtitle: String? = null,
    onBackClick: () -> Unit,
    queueActions: @Composable (DownloadGroup) -> Unit,
    onMediaClick: (OfflineMediaItem) -> Unit,
    onTogglePause: (String) -> Unit,
    onCancelDownload: (String) -> Unit
) {
    var selectedTab by rememberSaveable { mutableStateOf(startTab) }
    var selectedFilter by rememberSaveable { mutableStateOf(if (startQueued) DownloadFilter.QUEUED else DownloadFilter.DOWNLOADING) }

    val running = activeDownloads[selectedTab to true]?.rows.orEmpty()
    val waiting = activeDownloads[selectedTab to false]?.rows.orEmpty()
    val downloading = selectedFilter == DownloadFilter.DOWNLOADING
    val group = activeDownloads[selectedTab to downloading]
    val visible = group?.rows.orEmpty()

    LaunchedEffect(selectedTab, running.isEmpty(), waiting.isEmpty()) {
        if (running.isEmpty() && waiting.isNotEmpty()) selectedFilter = DownloadFilter.QUEUED
        if (waiting.isEmpty()) selectedFilter = DownloadFilter.DOWNLOADING
    }

    val displayedLibrary = when (selectedTab) {
        MediaTypeTab.ANIME -> animeItems
        MediaTypeTab.MANGA -> mangaItems
        MediaTypeTab.NOVELS -> emptyList()
    }
    val libraryCount = when (selectedTab) {
        MediaTypeTab.ANIME -> animeItems.size
        MediaTypeTab.MANGA -> mangaItems.size
        MediaTypeTab.NOVELS -> books.size
    }

    val motion = LocalDownloadMotion.current
    val colors = MaterialTheme.colorScheme
    val hasQueue = running.isNotEmpty() || waiting.isNotEmpty()
    val gutter = if (LocalConfiguration.current.screenWidthDp < 380) 12.dp else 18.dp
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 104.dp),
        modifier = Modifier.fillMaxSize().background(colors.background).safeDrawingPadding(),
        contentPadding = PaddingValues(
            start = gutter,
            end = gutter,
            top = 4.dp,
            bottom = 28.dp
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "topBar", span = { GridItemSpan(maxLineSpan) }) {
            DownloadsTopBar(onBackClick = onBackClick)
        }

        item(key = "switcher", span = { GridItemSpan(maxLineSpan) }) {
            MediaTypeSwitcher(
                selectedTab = selectedTab,
                animeCount = animeItems.size,
                novelCount = books.size.takeIf {
                    it > 0 || activeDownloads.keys.any { it.first == MediaTypeTab.NOVELS } || selectedTab == MediaTypeTab.NOVELS
                },
                mangaCount = mangaItems.size,
                onTabSelected = { selectedTab = it }
            )
        }

        if (hasQueue) {
            item(key = "filters", span = { GridItemSpan(maxLineSpan) }) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    DownloadFilterRow(
                        selectedFilter = selectedFilter,
                        downloadingCount = running.size,
                        queuedCount = waiting.size,
                        onFilterSelected = { selectedFilter = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (group != null) queueActions(group)
                }
            }
        }

        items(
            items = visible,
            contentType = { "transfer" },
            key = { "active_${it.id}" },
            span = { GridItemSpan(maxLineSpan) }
        ) { download ->
            ActiveDownloadCard(
                item = download,
                onTogglePause = onTogglePause,
                onCancel = onCancelDownload
            )
        }

        if (hasQueue && visible.isEmpty()) {
            item(key = "emptyQueue", span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = stringResource(
                        if (downloading) R.string.downloads_no_running else R.string.downloads_no_waiting
                    ),
                    modifier = Modifier.padding(vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = downloadMutedTextColor
                )
            }
        }

        item(key = "libraryHeader", span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (hasQueue) 8.dp else 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.downloads_saved),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.onBackground
                    )
                    if (!librarySubtitle.isNullOrBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = librarySubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = downloadMutedTextColor,
                            maxLines = 1
                        )
                    }
                }
                if (libraryCount > 0) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.onBackground.copy(alpha = 0.08f))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = libraryCount.toString(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = downloadMutedTextColor
                        )
                    }
                }
            }
        }

        if (selectedTab == MediaTypeTab.NOVELS) {
            if (books.isEmpty()) {
                item(key = "emptyNovels", span = { GridItemSpan(maxLineSpan) }) {
                    EmptyDownloadsState(
                        tab = MediaTypeTab.NOVELS
                    )
                }
            } else {
                items(books, contentType = { "book" }, key = { "book_${it.id}" }, span = { GridItemSpan(maxLineSpan) }) { book ->
                    val sizeText = sizes.getValue(book.id)
                    OfflineBookCard(
                        book = book,
                        sizeText = sizeText,
                        onOpen = { onOpenBook(book) },
                        onDelete = { onDeleteBook(book) }
                    )
                }
            }
        } else if (displayedLibrary.isEmpty()) {
            item(key = "emptyLibrary", span = { GridItemSpan(maxLineSpan) }) {
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = { motion.page(targetState == MediaTypeTab.MANGA) },
                    label = "Offline library hint"
                ) { tab ->
                    EmptyDownloadsState(tab = tab)
                }
            }
        } else {
            items(
                items = displayedLibrary,
                contentType = { "poster" },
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

@Composable
private fun EmptyDownloadsState(
    tab: MediaTypeTab,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val (titleRes, hintRes, icon) = when (tab) {
        MediaTypeTab.ANIME -> Triple(
            R.string.downloads_empty_anime,
            R.string.downloads_hint_anime,
            Icons.Rounded.OfflinePin
        )
        MediaTypeTab.MANGA -> Triple(
            R.string.downloads_empty_manga,
            R.string.downloads_hint_manga,
            Icons.Rounded.OfflinePin
        )
        MediaTypeTab.NOVELS -> Triple(
            R.string.downloads_empty_novels,
            R.string.downloads_hint_novels,
            Icons.Rounded.AutoStories
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(colors.primary.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = colors.primary
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(hintRes),
            modifier = Modifier.widthIn(max = 280.dp),
            style = MaterialTheme.typography.bodySmall,
            color = downloadMutedTextColor,
            textAlign = TextAlign.Center
        )
    }
}
