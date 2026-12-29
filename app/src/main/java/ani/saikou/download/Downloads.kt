package ani.saikou.download

import android.app.Activity
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.*
import ani.saikou.R
import ani.saikou.toast
import ani.saikou.media.Media
import ani.saikou.media.anime.Episode
import ani.saikou.parsers.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
internal data class Input(val url: String, val headers: Map<String, String>)

@Serializable
internal data class DownloadSubtitle(
    val input: Input,
    val label: String = "",
    val isDefault: Boolean = false
)

@Serializable
internal data class Stream(
    val video: Input,
    val audio: List<Input>,
    // Older queued downloads stored a single external track here.
    private val subtitle: Input? = null,
    val hls: Boolean = false,
    val subtitles: List<DownloadSubtitle> = emptyList()
) {
    val tracks get() = subtitles.ifEmpty { listOfNotNull(subtitle?.let { DownloadSubtitle(it) }) }
}

internal fun VideoExtractor.stream(video: Video): Stream = Stream(
    video = Input(video.file.url, video.file.headers),
    audio = audioTracks.map { Input(it.url, it.headers ?: video.file.headers) },
    hls = video.format == VideoType.M3U8,
    subtitles = subtitles.map { sub ->
        val headers = video.file.headers.filterKeys { it.equals("Referer", true) } +
            sub.file.headers + sub.headers.orEmpty()
        DownloadSubtitle(Input(sub.file.url, headers), sub.language, sub.isDefault)
    }
)

@Serializable
internal data class Download(
    val mediaId: Int, val title: String, val adult: Boolean, val number: String,
    val source: Int, val server: String, val quality: Int?, val index: Int,
    val link: String?, val extra: Map<String, String>?, val directory: String,
    val stream: Stream? = null, val id: String = UUID.randomUUID().toString(),
    val state: String = "Queued",
    val cover: String? = null,
    val episodeTitle: String? = null,
    val score: Int? = null,
    val releasing: Boolean = false,
    val manga: Boolean = false,
    val country: String? = null,
    val description: String? = null,
    val seasonNumber: Int? = null,
    val seasonEpisodeNumber: Int? = null,
    val thumbnail: Input? = null,
    val sub: Boolean = false,
    val dub: Boolean = false,
    val filler: Boolean = false,
    val watched: Boolean = false,
    val pageCount: Int = 0,
    val bytes: Long = 0,
    val extension: String = "mkv",
    val torrentio: Boolean = false,
    val banner: String? = null,
    val shareLink: String? = null,
    val totalEpisodes: Int? = null,
    val torrentHash: String? = null
) {
    val novel get() = extension == "epub"
    val tab get() = when {
        novel -> MediaTypeTab.NOVELS
        manga -> MediaTypeTab.MANGA
        else -> MediaTypeTab.ANIME
    }
    val file get() = File(directory, if (manga) "$id.pages" else "$id.$extension")
    val poster get() = File(directory, "$mediaId-cover.jpg")
    val still get() = File(directory, "$id.jpg")
    val key get() = Triple(tab, if (novel) title else mediaId.toString(), number)
    val label get() = if (novel) "EPUB" else if (manga) "Chapter $number" else "Episode $number"
    val available get() = if (manga) file.isDirectory else file.isFile
    val partial get() = File(directory, "$id.part")
    val workspace get() = File(directory, "$id.work")
    val ready get() = state == "Saved"
    val failed get() = !ready && state != "Paused" && state != "Queued"
}

internal fun String.torrentInfoHash(): String? {
    if (!startsWith("magnet:?", true)) return null
    return substringAfter('?').splitToSequence('&')
        .firstOrNull { it.startsWith("xt=urn:btih:", true) }
        ?.substringAfterLast(':')?.lowercase()?.takeIf { it.isNotBlank() }
}

private fun String?.metadataText(): String? =
    this?.trim()?.takeUnless { it.isEmpty() || it.equals("null", ignoreCase = true) }

internal val Download.needsSynopsis: Boolean
    get() = !manga && !novel && description.metadataText() == null

// Discord can resolve remote artwork, but cannot access the local still or request headers.
internal val Download.remoteThumbnail: Input?
    get() = thumbnail?.takeIf {
        it.url.startsWith("https://") || it.url.startsWith("http://")
    }?.copy(headers = emptyMap())

internal val Download.needsEpisodeMetadata: Boolean
    get() = !manga && !novel && (needsSynopsis || remoteThumbnail == null)

internal fun Download.withEpisodeDetails(details: Map<String, Episode>): Download {
    if (manga || details.isEmpty()) return this
    // The API keys episodes by their integer number. Never round a special such as 1.5.
    val normalized = number.substringBefore('.').toIntOrNull()
        ?.takeIf { number.substringAfter('.', "").all { digit -> digit == '0' } }
    val episode = details[number] ?: normalized?.let { details[it.toString()] } ?: return this
    return copy(
        episodeTitle = episode.title.metadataText() ?: episodeTitle,
        description = episode.desc.metadataText() ?: description,
        seasonNumber = episode.seasonNumber ?: seasonNumber,
        seasonEpisodeNumber = episode.seasonEpisodeNumber ?: seasonEpisodeNumber,
        thumbnail = episode.thumb?.takeIf { it.url.isNotBlank() }?.let { Input(it.url, it.headers) } ?: thumbnail
    )
}

internal data class TransferState(val progress: Float, val manga: Boolean)

internal object Downloads {
    val items = MutableStateFlow<List<Download>>(emptyList())
    val transfers = MutableStateFlow<Map<String, TransferState>>(emptyMap())
    private var loaded = false
    private lateinit var progress: android.content.SharedPreferences
    private val cleanup = CoroutineScope(Dispatchers.IO)

    fun checkpoint(id: String) = progress.getFloat(id, 0f)

    @Synchronized
    fun reportProgress(id: String, fraction: Float, reset: Boolean = false) {
        if (items.value.none { it.id == id && !it.ready }) return
        val previous = transfers.value[id]?.progress ?: return
        val value = if (reset) fraction else maxOf(previous, fraction)
        if (value == previous) return
        transfers.update { if (id in it) it + (id to it.getValue(id).copy(progress = value)) else it }
        if (reset || (previous * 100).toInt() != (value * 100).toInt()) {
            progress.edit().putFloat(id, value).apply()
        }
    }

    private fun discard(item: Download) {
        progress.edit().remove(item.id).apply()
        if (item.id in transfers.value) return // The worker cleans up after closing its streams.
        cleanup.launch { item.clearTemporaryFiles() }
    }

    // A replacement worker must wait for the old worker to close its files.
    val workerLock = Mutex()

    suspend fun restore(context: Context) {
        load(context)
        val network = context.getSystemService(ConnectivityManager::class.java)
        combine(items, transfers.distinctUntilChangedBy { it.keys }) { queue, active ->
            active.isEmpty() && queue.any { it.state == "Queued" }
        }.distinctUntilChanged().collectLatest { idle ->
            if (!idle) return@collectLatest
            if (!workerLock.isLocked) schedule(context, ExistingWorkPolicy.KEEP)
            // KEEP may retain an unfinished work chain after process death. Give normal
            // scheduling a chance, then recover once per idle period while foregrounded.
            delay(10_000)
            val capabilities = network.getNetworkCapabilities(network.activeNetwork)
            if (capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) != true ||
                !workerLock.tryLock()) return@collectLatest
            try {
                if (transfers.value.isEmpty() && items.value.any { it.state == "Queued" }) {
                    android.util.Log.i("SaikouDownloads", "Re-scheduling idle download queue")
                    schedule(context, ExistingWorkPolicy.REPLACE)
                }
            } finally {
                workerLock.unlock()
            }
        }
    }

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        // Retire the old export grant without touching files already copied out.
        val folder = context.getSharedPreferences("download_folder", Context.MODE_PRIVATE)
        folder.getString("tree", null)?.let { tree ->
            val flags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            try {
                context.contentResolver.releasePersistableUriPermission(android.net.Uri.parse(tree), flags)
            } catch (_: SecurityException) {
                // The user may already have revoked the grant.
            }
            folder.edit().remove("tree").apply()
        }
        progress = context.getSharedPreferences("download_progress", Context.MODE_PRIVATE)
        val prefs = context.getSharedPreferences("episodes", Context.MODE_PRIVATE)
        val decoder = Json { ignoreUnknownKeys = true }
        items.value = prefs.all.values.mapNotNull {
            runCatching { decoder.decodeFromString<Download>(it as String) }.getOrNull()
        }.sortedWith(compareBy({ it.title }, { it.number.toDoubleOrNull() }))
        loaded = true
    }

    @Synchronized
    fun cancelQueue(context: Context, series: Download) {
        val editor = context.getSharedPreferences("episodes", Context.MODE_PRIVATE).edit()
        items.value = items.value.filterNot {
            val cancel = it.tab == series.tab && (!series.novel || it.title == series.title) && it.mediaId == series.mediaId && (it.state == "Queued" || it.state == "Paused")
            if (cancel) {
                editor.remove(it.id)
                discard(it)
            }
            cancel
        }
        editor.apply()
    }

    @Synchronized
    fun retry(context: Context, failed: List<Download>) {
        change(context, add = failed.filter { it in items.value }.map { it.copy(state = "Queued") })
    }

    @Synchronized
    fun finish(context: Context, item: Download, enriched: Download, output: File = item.partial) {
        if (item !in items.value) return
        if (!enriched.file.exists()) {
            check((item.manga || output.length() > 0) && output.renameTo(enriched.file))
        }
        change(context, item, listOf(enriched.copy(
            torrentHash = item.torrentHash ?: item.stream?.video?.url?.torrentInfoHash(),
            state = "Saved", stream = null, link = null, extra = null, thumbnail = enriched.remoteThumbnail,
            pageCount = if (item.manga) item.file.list()?.size ?: 0 else 0,
            bytes = if (item.manga) item.file.listFiles()?.sumOf { it.length() } ?: 0 else enriched.file.length()
        )))
    }

    @Synchronized
    fun updateMetadata(context: Context, mediaId: Int, details: Map<String, Episode>) {
        val editor = context.getSharedPreferences("episodes", Context.MODE_PRIVATE).edit()
        val updated = items.value.map { item ->
            if (item.mediaId != mediaId || !item.needsEpisodeMetadata || !item.ready) return@map item
            val updatedItem = item.withEpisodeDetails(details)
            val enriched = (if (item.needsSynopsis) updatedItem else item)
                .copy(thumbnail = updatedItem.remoteThumbnail, episodeTitle = item.episodeTitle.metadataText() ?: updatedItem.episodeTitle)
            if (enriched != item) editor.putString(item.id, Json.encodeToString(enriched))
            enriched
        }
        editor.apply()
        items.value = updated
    }

    @Synchronized
    fun deleteSaved(context: Context, item: Download) {
        val current = items.value.find { it.id == item.id && it.ready } ?: return
        val file = current.file
        if (file.exists() && !(if (current.manga) file.deleteRecursively() else file.delete())) {
            toast(context.getString(R.string.delete_download_error))
            return
        }
        current.still.delete()
        change(context, current)
        if (items.value.none { it.poster == current.poster }) current.poster.delete()
    }

    fun enqueue(context: Context, item: Download, previous: Download? = null): Boolean {
        if (!change(context, previous, listOf(item))) return false
        toast(context.getString(R.string.starting_download))
        return true
    }

    @Synchronized
    fun change(context: Context, old: Download? = null, add: List<Download> = emptyList()): Boolean {
        load(context)
        if (old != null && old !in items.value) return false
        val editor = context.getSharedPreferences("episodes", Context.MODE_PRIVATE).edit()
        val before = items.value
        val list = before.toMutableList()
        if (old != null) {
            list.remove(old)
            editor.remove(old.id)
        }
        val replacements = add.filter { it.state == "Queued" }.map { it.key }.toSet()
        list.removeAll {
            val retry = !it.ready && it.state != "Queued" && it.key in replacements &&
                (it.state != "Paused" || add.any { candidate -> candidate.id == it.id })
            if (retry) editor.remove(it.id)
            retry
        }
        val seen = list.mapTo(mutableSetOf()) { it.key }
        var queued = false
        for (item in add) {
            if (!seen.add(item.key)) continue
            if (item.state == "Queued") queued = true
            list.add(item)
            editor.putString(item.id, Json.encodeToString(item))
        }
        editor.apply()
        items.value = list
        // Notify only committed transitions. A stale worker may finish after a pause or cancellation.
        val failures = list.filter { it.failed }.associateBy { it.id }
        before.filter { it.failed && it.id !in failures }.forEach { DownloadFailureNotifications.clear(context, it) }
        add.filter { it.failed && failures[it.id] === it }.forEach { DownloadFailureNotifications.show(context, it) }
        val retained = list.filterNot { it.ready }.mapTo(hashSetOf()) { it.id }
        before.filter { !it.ready && it.id !in retained }.forEach(::discard)
        if (queued) schedule(context, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return queued
    }

    private fun schedule(context: Context, policy: ExistingWorkPolicy) {
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("anime-downloads", policy, request)
    }
}

internal fun Download.clearTemporaryFiles() {
    workspace.deleteRecursively()
    partial.deleteRecursively()
}

fun downloadEpisode(
    activity: Activity, media: Media, episode: Episode,
    extractor: VideoExtractor, video: Video, index: Int
): String? {
    val selected = media.selected ?: return "Reopen the server list."
    val directory = File(activity.filesDir, "episodes").absolutePath
    val item = Download(media.id, media.userPreferredName, media.isAdult, episode.number,
        selected.source, extractor.server.name, video.quality, index,
        episode.link, episode.extra, directory,
        extractor.stream(video), torrentHash = video.file.url.torrentInfoHash(),
        torrentio = extractor is ani.saikou.parsers.anime.extractors.TorrentioExtractor,
        cover = media.cover, episodeTitle = episode.title, score = media.meanScore,
        banner = media.banner, shareLink = media.shareLink, totalEpisodes = media.anime?.totalEpisodes,
        releasing = media.status == "RELEASING", description = episode.desc,
        seasonNumber = episode.seasonNumber, seasonEpisodeNumber = episode.seasonEpisodeNumber,
        thumbnail = episode.thumb?.takeIf { it.url != media.cover }?.let { Input(it.url, it.headers) },
        sub = episode.isSub, dub = episode.isDub, filler = episode.filler,
        watched = (episode.number.toFloatOrNull() ?: Float.MAX_VALUE) <= (media.userProgress ?: -1))
        .withEpisodeDetails(media.anime?.tmdbEpisodes.orEmpty())
    Downloads.load(activity)
    val existing = Downloads.items.value.firstOrNull { it.key == item.key }
    if (existing?.ready == true && existing.available) return null
    if (existing?.state == "Paused")
        return "Paused. Resume this episode in Downloads."
    if (existing?.state == "Queued") return null
    val sameStream = existing != null && !existing.ready && existing.source == item.source &&
        existing.server == item.server && existing.quality == item.quality && existing.index == index
    val next = if (sameStream && existing != null) item.copy(id = existing.id, directory = existing.directory) else item
    return if (Downloads.enqueue(activity, next, existing)) null else "Download changed. Try again."
}
