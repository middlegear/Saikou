package ani.saikou.download

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import ani.saikou.R
import ani.saikou.compose.SaikouTheme
import ani.saikou.download.ui.DownloadMotion
import ani.saikou.download.ui.LocalDownloadMotion
import ani.saikou.initActivity
import ani.saikou.isOnline
import ani.saikou.loadData
import ani.saikou.media.Media
import ani.saikou.media.anime.Anime
import ani.saikou.media.anime.Episode
import ani.saikou.media.anime.mpv.MediaBridge
import ani.saikou.media.anime.mpv.PlayerActivity
import ani.saikou.media.details.MediaDetailsActivity
import ani.saikou.media.manga.Manga
import ani.saikou.parsers.*
import ani.saikou.settings.UserInterfaceSettings
import ani.saikou.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DownloadsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        initActivity(this)
        lifecycleScope.launch(Dispatchers.IO) {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                Downloads.restore(applicationContext)
            }
        }
        lifecycleScope.launch {
            val settings = withContext(Dispatchers.IO) {
                Downloads.load(applicationContext)
                loadData<UserInterfaceSettings>("ui_settings", this@DownloadsActivity, false) ?: UserInterfaceSettings()
            }
            showLibrary(savedInstanceState, settings.darkMode, DownloadMotion(if (settings.layoutAnimations) settings.animationSpeed else 0f))
        }
    }

    private fun showLibrary(savedInstanceState: Bundle?, darkMode: Boolean?, motion: DownloadMotion) {
        setContent {
            SaikouTheme(forceDarkTheme = darkMode) {
                CompositionLocalProvider(LocalDownloadMotion provides motion) {
                    Surface(Modifier.fillMaxSize(), color = ani.saikou.settings.components.settingsBackground, contentColor = MaterialTheme.colorScheme.onBackground) {
                        val entrance = remember {
                            MutableTransitionState(savedInstanceState != null || motion.normal == 0).apply {
                                targetState = true
                            }
                        }
                        AnimatedVisibility(entrance, enter = fadeIn(tween(motion.normal)) +
                            slideInVertically(tween(motion.normal)) { it / 12 }) {
                            Library()
                        }
                    }
                }
            }
        }
    }

    private var resumeCount by mutableIntStateOf(0)

    override fun onResume() {
        super.onResume()
        resumeCount++
    }

    private data class LibraryData(
        val saved: Map<Pair<Boolean, Int>, List<Download>>,
        val anime: List<OfflineMediaItem>,
        val manga: List<OfflineMediaItem>,
        val books: List<Download>,
        val sizes: Map<String, String>,
        val totals: Map<Pair<Boolean, Int>, String>,
        val total: String?
    )

    private fun prepareLibrary(library: List<Download>): LibraryData {
        val ready = library.filter { it.ready }
        val saved = ready.filterNot { it.novel }.groupBy { it.manga to it.mediaId }
            .mapValues { (_, items) -> items.sortedBy { it.number.toDoubleOrNull() } }
        val posters = saved.values.map { show ->
            val info = show.first()
            val poster = info.poster.takeIf { it.isFile }
            OfflineMediaItem(
                id = info.mediaId, title = info.title,
                savedCount = show.size,
                rating = info.score?.let { (it / 10.0).toString() }.orEmpty(),
                coverVersion = poster?.lastModified(),
                coverPath = poster?.path ?: show.firstNotNullOfOrNull { it.cover }.orEmpty(),
                manga = info.manga,
                isReleasing = info.releasing
            )
        }
        val bytes = ready.associate { it.id to (it.bytes.takeIf { size -> size > 0 } ?: it.file.length()) }
        val sizes = bytes.mapValues { android.text.format.Formatter.formatFileSize(this, it.value) }
        val total = if (ready.isEmpty()) null else android.text.format.Formatter.formatFileSize(this, bytes.values.sum())
        val totals = saved.mapValues { (_, entries) ->
            android.text.format.Formatter.formatFileSize(this, entries.sumOf { bytes.getValue(it.id) })
        }
        return LibraryData(saved, posters.filterNot { it.manga }, posters.filter { it.manga },
            ready.filter { it.novel }, sizes, totals, total)
    }

    private data class QueueData(
        val pending: Map<String, Download>,
        val groups: Map<Pair<MediaTypeTab, Boolean>, DownloadGroup>
    )

    private fun prepareQueue(library: List<Download>, transfers: Map<String, TransferState>, failureId: String?): QueueData {
        val pending = library.filterNot { it.ready }.sortedWith(
            compareBy<Download> { it.id != failureId }.thenBy { it.id !in transfers }
        )
        val queue = pending.map { item ->
            val running = item.id in transfers && item.state == "Queued"
            val held = item.state == "Paused"
            val progress = transfers[item.id]?.progress ?: Downloads.checkpoint(item.id)
            val failed = item.failed
            val status = when {
                held -> "Paused"
                running -> "Downloading"
                item.state == "Queued" -> "Waiting"
                else -> item.state
            }
            ActiveDownloadItem(item.id, if (item.novel) item.number else item.title, item.label, status,
                progress, item.cover.orEmpty(), held, failed, running, item.tab)
        }
        val byId = pending.associateBy { it.id }
        val groups = queue.groupBy { it.tab to it.active }.mapValues { (_, rows) ->
            val items = rows.map { byId.getValue(it.id) }
            val cancellable = items.filter { it.state == "Queued" || it.state == "Paused" }
            fun series(item: Download) = item.mediaId to item.title.takeIf { item.novel }
            val counts = cancellable.groupingBy(::series).eachCount()
            DownloadGroup(rows, items.filter { it.failed },
                cancellable.firstOrNull { counts.getValue(series(it)) > 1 })
        }
        return QueueData(byId, groups)
    }

    @Composable
    private fun Library() {
        val library by Downloads.items.collectAsState()
        var removal by remember { mutableStateOf<Download?>(null) }
        var cancelShow by remember { mutableStateOf<Download?>(null) }
        val context = this
        var selectedShow by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<Int?>(null) }
        var manga by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        val failureId = intent.getStringExtra(DownloadFailureNotifications.ITEM_ID)
        val data by produceState<LibraryData?>(null, library, resumeCount) {
            value = withContext(Dispatchers.IO) { prepareLibrary(library) }
        }
        val queueData by produceState<QueueData?>(null, library, failureId) {
            Downloads.transfers.distinctUntilChangedBy { it.keys }.collect { transfers ->
                value = withContext(Dispatchers.IO) { prepareQueue(library, transfers, failureId) }
            }
        }
        val prepared = data ?: return
        val (pending, queue) = queueData ?: return
        val failure = pending[failureId]?.takeIf { it.failed }
        val headerSubtitle = listOfNotNull(prepared.total,
            pending.size.takeIf { it > 0 }?.let { "$it in queue" }).joinToString(" \u00b7 ").ifBlank { null }
        val libraryState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
        val motion = LocalDownloadMotion.current
        BackHandler(enabled = selectedShow != null) { selectedShow = null }
        AnimatedContent(
            targetState = selectedShow,
            transitionSpec = { motion.page(forward = targetState != null) },
            label = "Download details"
        ) { showId ->
            if (showId == null) libraryState.SaveableStateProvider("library") {
                ani.saikou.download.ui.DownloadsScreen(
                    animeItems = prepared.anime, mangaItems = prepared.manga,
                    books = prepared.books, sizes = prepared.sizes,
                    onDeleteBook = { removal = it },
                    onDeleteSelection = { tab, ids ->
                        val targets = if (tab == MediaTypeTab.NOVELS) {
                            prepared.books.filter { it.id in ids }
                        } else {
                            ids.flatMap { prepared.saved[(tab == MediaTypeTab.MANGA) to it.toInt()].orEmpty() }
                        }
                        lifecycleScope.launch(Dispatchers.IO) {
                            targets.forEach { Downloads.deleteSaved(applicationContext, it) }
                        }
                    },
                    onOpenBook = { book ->
                        openBook(book)
                    },
                    startTab = failure?.tab ?: if (intent.getBooleanExtra("manga", false)) MediaTypeTab.MANGA else MediaTypeTab.ANIME,
                    startQueued = failure != null, activeDownloads = queue,
                    librarySubtitle = headerSubtitle,
                    onBackClick = ::finish,
                    onMediaClick = { manga = it.manga; selectedShow = it.id },
                    queueActions = { group ->
                        val failed = group.failed
                        val first = group.cancelSeries
                        if (failed.isNotEmpty() || first != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (failed.isNotEmpty()) {
                                    TextButton(
                                        onClick = { lifecycleScope.launch(Dispatchers.IO) { Downloads.retry(context, failed) } },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(getString(ani.saikou.R.string.downloads_retry_failed))
                                    }
                                }
                                if (first != null) {
                                    TextButton(
                                        onClick = { cancelShow = first },
                                        colors = ButtonDefaults.textButtonColors(
                                            contentColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
                                        ),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(getString(ani.saikou.R.string.downloads_cancel_series))
                                    }
                                }
                            }
                        }
                    },
                    onTogglePause = { id ->
                        pending[id]?.let { item ->
                            when {
                                item.state == "Queued" -> lifecycleScope.launch(Dispatchers.IO) { Downloads.change(context, item, listOf(item.copy(state = "Paused"))) }
                                else -> lifecycleScope.launch(Dispatchers.IO) { Downloads.retry(context, listOf(item)) }
                            }
                        }
                    },
                    onCancelDownload = { id ->
                        pending[id]?.let { lifecycleScope.launch(Dispatchers.IO) { Downloads.change(context, it) } }
                    }
                )
            } else {
                val id = showId
                val show = prepared.saved[manga to id].orEmpty()
                LaunchedEffect(id, manga, resumeCount) {
                    withContext(Dispatchers.IO) {
                        if (show.any { it.needsEpisodeMetadata } && ani.saikou.isOnline(context)) {
                            val details = ani.saikou.others.TheMovieDatabase.getEpisodeDetails(id)
                            if (!details.isNullOrEmpty()) Downloads.updateMetadata(context, id, details)
                        }
                    }
                }
                if (show.isEmpty()) LaunchedEffect(id) { selectedShow = null }
                else OfflineEpisodes(show, prepared.sizes, prepared.totals.getValue(manga to id), onBack = { selectedShow = null },
                    onShowAll = { openContent(show.first()) },
                    onDeleteSelection = { entries ->
                        lifecycleScope.launch(Dispatchers.IO) {
                            entries.forEach { Downloads.deleteSaved(applicationContext, it) }
                        }
                    },
                    onOpen = { play(it, show) }, onDelete = { removal = it }, resumeCount = resumeCount)
            }
        }
        cancelShow?.let { item ->
            AlertDialog(onDismissRequest = { cancelShow = null },
                title = { Text("Cancel downloads for ${item.title}?") },
                text = { Text("Saved episodes will stay on this device.") },
                dismissButton = { TextButton(onClick = { cancelShow = null }) { Text("Keep downloading") } },
                confirmButton = { TextButton(onClick = {
                    lifecycleScope.launch(Dispatchers.IO) { Downloads.cancelQueue(context, item) }
                    cancelShow = null
                }) { Text("Cancel all") } })
        }
        removal?.let { item ->
            AlertDialog(onDismissRequest = { removal = null },
                title = { Text(getString(item.deleteQuestion)) },
                dismissButton = { TextButton(onClick = { removal = null }) { Text("Cancel") } },
                confirmButton = { TextButton(onClick = {
                    lifecycleScope.launch(Dispatchers.IO) { Downloads.deleteSaved(context, item) }
                    removal = null
                }) { Text("Delete") } })
        }
    }

    private fun openBook(book: Download) = lifecycleScope.launch {
        val uri = withContext(Dispatchers.IO) {
            androidx.core.content.FileProvider.getUriForFile(this@DownloadsActivity, "$packageName.provider", book.file)
        }
        startActivity(Intent(this@DownloadsActivity, ani.saikou.media.novel.novelreader.NovelReaderActivity::class.java)
            .setAction(Intent.ACTION_VIEW).setDataAndType(uri, "application/epub+zip")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    private fun openContent(item: Download) {
        if (!isOnline(this)) {
            toast(getString(R.string.no_internet))
            return
        }
        val media = Media(
            id = item.mediaId, name = item.title, nameRomaji = item.title,
            userPreferredName = item.title, cover = item.cover, banner = item.banner,
            isAdult = item.adult, shareLink = item.shareLink,
            anime = if (item.manga) null else Anime(totalEpisodes = item.totalEpisodes),
            manga = if (item.manga) Manga() else null,
            countryOfOrigin = item.country, meanScore = item.score
        )
        startActivity(Intent(this, MediaDetailsActivity::class.java)
            .putExtra("media", media)
            .putExtra(MediaDetailsActivity.EXTRA_OPEN_CONTENT, true))
    }

    private fun play(item: Download, show: List<Download>) {
        if (item.manga) {
            startActivity(Intent(this, ani.saikou.media.manga.mangareader.MangaReaderActivity::class.java)
                .putExtra("offlineChapter", item.id))
            return
        }
        lifecycleScope.launch {
            val episodes = withContext(Dispatchers.IO) {
                show.filter { it.ready && it.file.isFile }
                    .associateTo(linkedMapOf()) {
                        val local = LocalExtractor(it.file.absolutePath)
                        it.number to Episode(it.number, title = it.episodeTitle, desc = it.description, selectedExtractor = local.server.name,
                            thumb = ani.saikou.FileUrl[it.remoteThumbnail?.url],
                            seasonNumber = it.seasonNumber, seasonEpisodeNumber = it.seasonEpisodeNumber,
                            extractors = mutableListOf(local), allStreams = true)
                    }
            }
            if (item.number !in episodes) return@launch
            MediaBridge.setMedia(Media(id = item.mediaId, name = item.title, nameRomaji = item.title,
                userPreferredName = item.title, cover = item.cover, banner = item.banner, isAdult = item.adult,
                shareLink = item.shareLink,
                anime = Anime(selectedEpisode = item.number, episodes = episodes, totalEpisodes = item.totalEpisodes)))
            startActivity(Intent(this@DownloadsActivity, PlayerActivity::class.java))
        }
    }
}

internal val Media.offline: Boolean
    get() = anime?.episodes?.values?.firstOrNull()?.extractors?.firstOrNull() is LocalExtractor

internal fun Episode.savedDownload(mediaId: Int): Download? =
    Downloads.items.value.firstOrNull {
        it.tab == MediaTypeTab.ANIME && it.mediaId == mediaId && it.number == number && it.ready && it.available
    }

internal fun Episode.downloadedCopy(mediaId: Int, matches: (Download) -> Boolean = { true }): Episode? {
    val item = savedDownload(mediaId)?.takeIf(matches) ?: return null
    val local = LocalExtractor(item.file.absolutePath, item.quality)
    return copy(selectedExtractor = local.server.name, selectedVideo = 0, selectedSubtitle = -1,
        extractors = mutableListOf(local), allStreams = true)
}

private class LocalExtractor(path: String, quality: Int? = null) : VideoExtractor() {
    override val server = VideoServer("Offline", path)
    init { videos = listOf(Video(quality, VideoType.CONTAINER, path)) }
    override suspend fun extract() = VideoContainer(videos)
}
