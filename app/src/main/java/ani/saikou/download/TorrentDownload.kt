package ani.saikou.download

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import ani.saikou.torrserver.TorrServerApiClient
import ani.saikou.torrserver.TorrServerService
import ani.saikou.torrserver.models.TorrentFile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.net.URLDecoder

internal class TorrentDownloadError(message: String) : IOException(message)

private val episodeMarker = Regex(
    """(?i)(?<![a-z0-9])(?:s(\d+)[ ._-]*)?e(?:p(?:isode)?)?[ ._-]*0*(\d+)(?!\d|\.\d)"""
)

internal fun selectTorrentFile(
    files: List<TorrentFile>, magnet: String, episode: Int? = null, season: Int? = null
): TorrentFile? {
    val name = magnet.substringAfter('?', "").split('&')
        .firstOrNull { it.startsWith("dn=") }?.substringAfter('=')
        ?.let { URLDecoder.decode(it, "UTF-8") }?.replace('\\', '/')?.trim()
    val extensions = setOf("mkv", "mp4", "m4v", "webm", "avi", "mov")
    val videos = files.filter { it.path.substringAfterLast('.').lowercase() in extensions }
    fun matchEpisode(candidates: List<TorrentFile>): TorrentFile? {
        if (episode == null) return null
        return candidates.singleOrNull { file ->
            val marker = episodeMarker.find(file.path.substringAfterLast('/'))
            val fileSeason = marker?.groupValues?.get(1)?.toIntOrNull()
            marker?.groupValues?.get(2)?.toIntOrNull() == episode &&
                (season == null || fileSeason == null || season == fileSeason)
        }
    }
    if (name.isNullOrBlank()) return videos.singleOrNull() ?: matchEpisode(videos)

    // Only use the index returned by TorrServer for the matched path.
    val suffix = if (name.last().isDigit()) "(?![0-9])" else ""
    val pattern = Regex(Regex.escape(name) + suffix, RegexOption.IGNORE_CASE)
    val paths = videos.filter { pattern.containsMatchIn(it.path.replace('\\', '/')) }
    val exact = paths.filter {
        val path = it.path.replace('\\', '/')
        path.equals(name, true) || path.endsWith("/$name", true)
    }
    if (exact.isNotEmpty()) return exact.singleOrNull()
    if (paths.isNotEmpty()) return paths.singleOrNull() ?: matchEpisode(paths)
    val base = name.substringAfterLast('/')
    return videos.singleOrNull { it.path.replace('\\', '/').substringAfterLast('/').equals(base, true) }
}

private suspend fun TorrServerApiClient.awaitFile(hash: String, magnet: String, item: Download): TorrentFile {
    repeat(120) {
        if (item !in Downloads.items.value) throw IOException("Stopped")
        val files = try {
            getTorrentFiles(hash)
        } catch (_: IOException) {
            emptyList()
        }
        if (files.isNotEmpty()) {
            return selectTorrentFile(files, magnet,
                item.seasonEpisodeNumber ?: item.number.toIntOrNull(), item.seasonNumber)
                ?: throw TorrentDownloadError("Could not identify the episode in this torrent")
        }
        delay(500)
    }
    throw TorrentDownloadError("Torrent metadata timed out")
}

// Keep the binding for the entire transfer. Never use the player's current stream controller.
internal suspend fun prepareTorrent(context: Context, item: Download, stream: Stream): Stream {
    val connected = CompletableDeferred<TorrServerService>()
    val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            connected.complete((binder as TorrServerService.LocalBinder).service)
        }

        override fun onServiceDisconnected(name: ComponentName) {
            connected.completeExceptionally(TorrentDownloadError("TorrServer disconnected"))
        }

        override fun onNullBinding(name: ComponentName) = onServiceDisconnected(name)
        override fun onBindingDied(name: ComponentName) = onServiceDisconnected(name)
    }
    val intent = Intent(context, TorrServerService::class.java)
    if (!context.bindService(intent, connection, Context.BIND_AUTO_CREATE)) {
        throw TorrentDownloadError("Unable to start TorrServer")
    }
    try {
        val service = withTimeoutOrNull(15_000) { connected.await() }
            ?: throw TorrentDownloadError("TorrServer did not start")
        return service.withDownloadServer { api ->
            val magnet = stream.video.url
            val hash = api.addTorrent(magnet, item.title)
            try {
                val file = withTimeoutOrNull(90_000) { api.awaitFile(hash, magnet, item) }
                    ?: throw TorrentDownloadError("Torrent metadata timed out")
                if (file.size <= 0) throw TorrentDownloadError("Missing torrent file size")
                val url = api.getStreamUrl(hash, file.path.substringAfterLast('/'), file.index)
                // Only the original magnet is persisted. The HTTP address can change on restart.
                val local = stream.copy(video = Input(url, emptyMap()))
                prepareDirect(item, local, TorrentSource(hash, file.index, file.size))
                    ?: throw TorrentDownloadError("Unexpected torrent playlist")
            } finally {
                withContext(NonCancellable) { api.removeTorrent(hash) }
            }
        }
    } finally {
        context.unbindService(connection)
    }
}

internal data class TorrentSource(val hash: String, val index: Int, val size: Long) {
    val identity get() = "torrent:$hash:$index:$size"
}

// Debrid URLs often omit the filename or redirect to a signed CDN URL.
internal fun File.containerExtension(): String? {
    val header = ByteArray(12)
    if (!isFile || length() < header.size) return null
    inputStream().use { java.io.DataInputStream(it).readFully(header) }
    return when {
        header[0] == 0x1a.toByte() && header[1] == 0x45.toByte() &&
            header[2] == 0xdf.toByte() && header[3] == 0xa3.toByte() -> "mkv"
        String(header, 4, 4, Charsets.US_ASCII) == "ftyp" -> "mp4"
        else -> null
    }
}
