package ani.saikou.download

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import ani.saikou.download.ui.DownloadMotion
import ani.saikou.download.ui.LocalDownloadMotion
import ani.saikou.initActivity
import ani.saikou.loadData
import ani.saikou.settings.UserInterfaceSettings
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import ani.saikou.compose.SaikouTheme
import ani.saikou.media.Media
import ani.saikou.media.anime.Anime
import ani.saikou.media.anime.Episode
import ani.saikou.media.anime.mpv.MediaBridge
import ani.saikou.media.anime.mpv.PlayerActivity
import ani.saikou.parsers.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DownloadsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        initActivity(this)
        Downloads.restore(this)
        val settings = loadData<UserInterfaceSettings>("ui_settings", toast = false) ?: UserInterfaceSettings()
        val motion = DownloadMotion(if (settings.layoutAnimations) settings.animationSpeed else 0f)
        setContent {
            SaikouTheme {
                CompositionLocalProvider(LocalDownloadMotion provides motion) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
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

    @Composable
    private fun Library() {
        val library by Downloads.items.collectAsState()
        val transfers by Downloads.transfers.collectAsState()
        var removal by remember { mutableStateOf<Download?>(null) }
        var cancelShow by remember { mutableStateOf<Download?>(null) }
        val context = this
        var selectedShow by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<Int?>(null) }
        var manga by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        val saved = remember(library) { library.filter { it.ready && !it.novel }.groupBy { it.manga to it.mediaId } }
        val pending = library.filterNot { it.ready }.sortedBy { it.id !in transfers }
        val posters = remember(saved) {
            saved.values.map { show ->
                val info = show.first()
                OfflineMediaItem(
                    id = info.mediaId, title = info.title,
                    savedCount = show.size,
                    rating = info.score?.let { (it / 10.0).toString() }.orEmpty(),
                    coverPath = info.poster.takeIf { it.isFile }?.path ?: show.firstNotNullOfOrNull { it.cover }.orEmpty(),
                    manga = info.manga,
                    isReleasing = info.releasing
                )
            }
        }
        val queue = pending.map { item ->
            val transfer = transfers[item.id]
            val running = transfer != null && item.state == "Queued"
            val held = item.state == "Paused"
            val progress = transfer?.progress ?: Downloads.checkpoint(item.id)
            val failed = item.state != "Queued" && !held
            val status = when {
                held -> "Paused"
                running && progress >= 1f -> "Saving"
                running -> "Downloading"
                item.state == "Queued" -> "Waiting"
                else -> item.state
            }
            ActiveDownloadItem(item.id, if (item.novel) item.number else item.title, "${item.label} · $status",
                progress, item.cover.orEmpty(), held, failed, running, item.tab)
        }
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
                    animeItems = posters.filterNot { it.manga }, mangaItems = posters.filter { it.manga },
                    books = library.filter { it.ready && it.novel },
                    onDeleteBook = { removal = it },
                    onOpenBook = { book ->
                        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".provider", book.file)
                        startActivity(Intent(context, ani.saikou.media.novel.novelreader.NovelReaderActivity::class.java)
                            .setAction(Intent.ACTION_VIEW).setDataAndType(uri, "application/epub+zip")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    },
                    startManga = intent.getBooleanExtra("manga", false), activeDownloads = queue,
                    onBackClick = ::finish,
                    onMediaClick = { manga = it.manga; selectedShow = it.id },
                    queueActions = { ids ->
                        val tabItems = pending.filter { it.id in ids }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            val failed = tabItems.filter { it.state !in listOf("Queued", "Paused") }
                            if (failed.isNotEmpty()) TextButton(onClick = { Downloads.retry(context, failed) }) {
                                Text("Retry failed")
                            }
                            val first = tabItems.firstOrNull { it.state in listOf("Queued", "Paused") }
                            if (first != null) TextButton(onClick = { cancelShow = first }) {
                                Text("Cancel series")
                            }
                        }
                    },
                    onTogglePause = { id ->
                        pending.find { it.id == id }?.let { item ->
                            when {
                                item.state == "Queued" -> Downloads.change(context, item, listOf(item.copy(state = "Paused")))
                                else -> Downloads.retry(context, listOf(item))
                            }
                        }
                    },
                    onCancelDownload = { id ->
                        pending.find { it.id == id }?.let { Downloads.change(context, it) }
                    }
                )
            } else {
                val id = showId
                val show = saved[manga to id].orEmpty().sortedBy { it.number.toDoubleOrNull() }
                LaunchedEffect(id, manga, resumeCount) {
                    if (show.any { it.needsEpisodeMetadata } && ani.saikou.isOnline(context)) {
                        withContext(Dispatchers.IO) {
                            val details = ani.saikou.others.TheMovieDatabase.getEpisodeDetails(id)
                            if (!details.isNullOrEmpty()) Downloads.updateMetadata(context, id, details)
                        }
                    }
                }
                if (show.isEmpty()) LaunchedEffect(id) { selectedShow = null }
                else OfflineEpisodes(show, onBack = { selectedShow = null },
                    onOpen = { play(it, show) }, onDelete = { removal = it }, resumeCount = resumeCount)
            }
        }
        cancelShow?.let { item ->
            AlertDialog(onDismissRequest = { cancelShow = null },
                title = { Text("Cancel downloads for ${item.title}?") },
                text = { Text("Saved episodes will stay on this device.") },
                dismissButton = { TextButton(onClick = { cancelShow = null }) { Text("Keep downloading") } },
                confirmButton = { TextButton(onClick = {
                    Downloads.cancelQueue(context, item)
                    cancelShow = null
                }) { Text("Cancel all") } })
        }
        removal?.let { item ->
            AlertDialog(onDismissRequest = { removal = null },
                title = {
                    Text(when {
                        item.manga -> "Delete this chapter?"
                        item.novel -> "Delete this book?"
                        else -> "Delete this episode?"
                    })
                },
                dismissButton = { TextButton(onClick = { removal = null }) { Text("Cancel") } },
                confirmButton = { TextButton(onClick = {
                    val current = library.find { it.id == item.id }
                    if (current != null && (!item.file.exists() || (if (item.manga) item.file.deleteRecursively() else item.file.delete()))) {
                        item.still.delete()
                        Downloads.change(context, current)
                        if (Downloads.items.value.none { it.poster == item.poster }) item.poster.delete()
                    } else android.widget.Toast.makeText(context, "Could not delete file", android.widget.Toast.LENGTH_SHORT).show()
                    removal = null
                }) { Text("Delete") } })
        }
    }

    private fun play(item: Download, show: List<Download>) {
        if (item.manga) {
            startActivity(Intent(this, ani.saikou.media.manga.mangareader.MangaReaderActivity::class.java)
                .putExtra("offlineChapter", item.id))
            return
        }
        val episodes = show.filter { it.ready && it.file.isFile }.sortedBy { it.number.toDoubleOrNull() }
            .associateTo(linkedMapOf()) {
                val local = LocalExtractor(it.file.absolutePath)
                it.number to Episode(it.number, title = it.episodeTitle, desc = it.description, selectedExtractor = local.server.name,
                    thumb = ani.saikou.FileUrl[it.remoteThumbnail?.url],
                    seasonNumber = it.seasonNumber, seasonEpisodeNumber = it.seasonEpisodeNumber,
                    extractors = mutableListOf(local), allStreams = true)
            }
        if (item.number !in episodes) return
        MediaBridge.setMedia(Media(id = item.mediaId, name = item.title, nameRomaji = item.title,
            userPreferredName = item.title, cover = item.cover, banner = item.banner, isAdult = item.adult,
            shareLink = item.shareLink,
            anime = Anime(selectedEpisode = item.number, episodes = episodes, totalEpisodes = item.totalEpisodes)))
        startActivity(Intent(this, PlayerActivity::class.java))
    }
}

internal val Media.offline: Boolean
    get() = anime?.episodes?.values?.firstOrNull()?.extractors?.firstOrNull() is LocalExtractor

private class LocalExtractor(path: String) : VideoExtractor() {
    override val server = VideoServer("Offline", path)
    init { videos = listOf(Video(null, VideoType.CONTAINER, path)) }
    override suspend fun extract() = VideoContainer(videos)
}
