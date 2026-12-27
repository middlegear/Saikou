package ani.saikou.download

import ani.saikou.defaultHeaders
import ani.saikou.okHttpClient
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/** Fetch HTTPS resources through Android's trust manager. FFmpeg only sees
 * generated local names, never file references supplied by the playlist. */
internal class HlsDownload(
    private val item: Download,
    private val directory: File,
    private val parallelism: Int,
    private val slots: Semaphore
) {
    private companion object {
        // All transfers to a rate-limited host observe the same backoff.
        val cooldowns = java.util.concurrent.ConcurrentHashMap<String, Long>()
    }

    private val client = okHttpClient.newBuilder().cache(null).build()
    private val uri = Regex("""URI="([^"]+)"""")
    private val bandwidth = Regex("""(?:[:,])BANDWIDTH=(\d+)""")
    private val nextId = AtomicInteger()
    private val completed = AtomicInteger()
    private data class Part(val url: HttpUrl, val file: File)

    private suspend fun request(url: HttpUrl, headers: Map<String, String>): Response {
        repeat(3) { attempt ->
            while (true) {
                val deadline = cooldowns[url.host] ?: break
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0) {
                    cooldowns.remove(url.host, deadline)
                    continue
                }
                if (remaining > 60000L) throw HttpError(429)
                if (item !in Downloads.items.value) throw IOException("Cancelled")
                delay(remaining.coerceAtMost(1000))
            }
            currentCoroutineContext().ensureActive()
            if (item !in Downloads.items.value) throw IOException("Cancelled")
            val builder = Request.Builder().url(url)
            (defaultHeaders + headers).forEach { (key, value) -> builder.header(key, value) }
            try {
                val response = client.newCall(builder.build()).execute()
                if (response.isSuccessful) return response
                response.close()
                if (response.code == 429) {
                    val retry = response.header("Retry-After")
                    val now = System.currentTimeMillis()
                    val until = retry?.toLongOrNull()?.coerceIn(1L, 86400L)?.let { now + it * 1000 }
                        ?: response.headers.getDate("Retry-After")?.time
                        ?: (now + (5000L shl attempt))
                    cooldowns.merge(url.host, maxOf(now + 1000L, until)) { a, b -> maxOf(a, b) }
                    if (attempt == 2 || until - now > 60000) throw HttpError(429)
                } else if (response.code < 500 || attempt == 2) throw HttpError(response.code)
            } catch (e: IOException) {
                if (attempt == 2 || e is HttpError) throw e
            }
            delay((500L shl attempt) + kotlin.random.Random.nextLong(300))
        }
        throw IOException("Server unavailable")
    }

    class HttpError(val status: Int) : IOException()

    // Retry the affected segment if the peer drops the connection mid-body.
    private suspend fun downloadPart(part: Part, headers: Map<String, String>) {
        repeat(2) { attempt ->
            val response = request(part.url, headers)
            try {
                response.use {
                    val temp = File(directory, part.file.name + ".tmp")
                    val bytes = temp.outputStream().use { itOut -> it.body.byteStream().copyTo(itOut) }
                    if (bytes == 0L || !temp.renameTo(part.file)) throw IOException("Incomplete segment")
                }
                return
            } catch (e: IOException) {
                if (attempt > 0) throw e
                delay(500)
            }
        }
    }

    suspend fun prepareSubtitles(stream: Stream): Stream {
        if (stream.tracks.isEmpty()) return stream
        directory.mkdirs()
        val tracks = stream.tracks.mapIndexed { index, track ->
            val input = track.input
            if (File(input.url).parentFile == directory) return@mapIndexed track
            val url = input.url.toHttpUrl()
            val ext = url.pathSegments.last().substringAfterLast('.').lowercase()
            if (ext == "m3u8") return@mapIndexed track
            val suffix = ext.takeIf { it in setOf("vtt", "ass", "ssa", "srt") } ?: "media"
            val file = File(directory, "subtitle$index.$suffix")
            slots.withPermit { downloadPart(Part(url, file), input.headers) }
            track.copy(input = Input(file.absolutePath, emptyMap()))
        }
        return stream.copy(subtitles = tracks)
    }

    suspend fun prepare(stream: Stream): Stream {
        directory.mkdirs()
        val headers = stream.video.headers
        val groups = mutableListOf<List<Part>>()
        val playlists = mutableListOf<File>()
        val contents = mutableListOf<String>()
        val subtitlePlaylists = mutableListOf<DownloadSubtitle>()
        suspend fun playlist(url: HttpUrl, depth: Int, subtitle: DownloadSubtitle? = null) {
            require(depth <= 3)
            val (base, lines) = request(url, headers).use { response ->
                response.request.url to response.body.string().lineSequence()
                    .map { it.trim().removePrefix("\uFEFF") }.filter { it.isNotBlank() }.toList()
            }
            require(lines.firstOrNull() == "#EXTM3U")
            val variant = lines.indices.filter { lines[it].startsWith("#EXT-X-STREAM-INF:") }
                .maxByOrNull { bandwidth.find(lines[it])?.groupValues?.get(1)?.toLongOrNull() ?: 0L }
            if (variant != null) {
                val group = Regex("""AUDIO="([^"]+)"""").find(lines[variant])?.groupValues?.get(1)
                playlist(requireNotNull(base.resolve(lines[variant + 1])), depth + 1)
                if (group != null) {
                    lines.filter { it.startsWith("#EXT-X-MEDIA:") && it.contains("TYPE=AUDIO") &&
                        it.contains("GROUP-ID=\"$group\"") && uri.containsMatchIn(it) }
                        .distinctBy { uri.find(it)!!.value }.forEach {
                            playlist(requireNotNull(base.resolve(uri.find(it)!!.groupValues[1])), depth + 1)
                        }
                }
                val subtitleGroup = Regex("""SUBTITLES="([^"]+)"""").find(lines[variant])?.groupValues?.get(1)
                if (subtitleGroup != null) {
                    for (track in hlsSubtitles(lines, subtitleGroup, base, headers)) {
                        if (stream.tracks.none { it.input.url == track.input.url }) {
                            playlist(track.input.url.toHttpUrl(), depth + 1, track)
                        }
                    }
                }
                return
            }

            val index = File(directory, "track${playlists.size}.m3u8")
            val parts = mutableListOf<Part>()
            val resources = mutableMapOf<HttpUrl, File>()
            fun local(path: String, suffix: String): String {
                val target = requireNotNull(base.resolve(path))
                return resources.getOrPut(target) {
                    File(directory, "part${nextId.incrementAndGet()}.$suffix").also { parts.add(Part(target, it)) }
                }.name
            }
            val fragmented = lines.any { it.startsWith("#EXT-X-MAP:") }
            val output = buildString {
                for (line in lines) {
                    when {
                        !line.startsWith("#") -> appendLine(local(line, if (fragmented) "m4s" else if (subtitle != null) "vtt" else "ts"))
                        line.startsWith("#EXT-X-KEY:") || line.startsWith("#EXT-X-MAP:") -> {
                            val suffix = if (line.startsWith("#EXT-X-KEY:")) "key" else "mp4"
                            val safe = uri.replace(line) { "URI=\"${local(it.groupValues[1], suffix)}\"" }
                            require(!safe.contains("URI=") || uri.containsMatchIn(safe))
                            appendLine(safe)
                        }
                        line == "#EXTM3U" || line.startsWith("#EXTINF:") ||
                            line.startsWith("#EXT-X-TARGETDURATION:") || line.startsWith("#EXT-X-VERSION:") ||
                            line.startsWith("#EXT-X-MEDIA-SEQUENCE:") || line.startsWith("#EXT-X-BYTERANGE:") ||
                            line == "#EXT-X-DISCONTINUITY" -> appendLine(line)
                    }
                }
                appendLine("#EXT-X-ENDLIST")
            }
            contents.add(output)
            groups.add(parts)
            playlists.add(index)
            if (subtitle != null) subtitlePlaylists.add(subtitle.copy(input = Input(index.absolutePath, emptyMap())))
        }
        playlist(stream.video.url.toHttpUrl(), 0)
        val parts = interleaveTracks(groups)
        require(parts.isNotEmpty())
        item.prepareWorkspace(contents + parts.map { it.file.name + ":" + resourceIdentity(it.url.toString()) }, hls = true)
        playlists.forEachIndexed { i, file -> file.writeText(contents[i]) }
        val missing = parts.filterNot { it.file.length() > 0 }
        completed.set(parts.size - missing.size)
        Downloads.reportProgress(item.id, completed.get().toFloat() / parts.size, reset = true)
        coroutineScope {
            val cursor = AtomicInteger()
            repeat(minOf(parallelism, missing.size)) {
                launch(Dispatchers.IO) {
                    while (true) {
                        if (item !in Downloads.items.value) return@launch
                        val part = missing.getOrNull(cursor.getAndIncrement()) ?: break
                        slots.withPermit { downloadPart(part, headers) }
                        val progress = completed.incrementAndGet().toFloat() / parts.size
                        Downloads.reportProgress(item.id, progress)
                    }
                }
            }
        }
        if (item !in Downloads.items.value || completed.get() != parts.size) throw IOException("Stopped")
        val tracks = playlists.map { Input(it.absolutePath, emptyMap()) }
        val audio = tracks.drop(1).filterNot { input -> subtitlePlaylists.any { it.input == input } }
        return Stream(tracks.first(), audio + stream.audio, subtitles = stream.tracks + subtitlePlaylists)
    }
}

internal fun hlsSubtitles(
    lines: List<String>, group: String, base: HttpUrl, headers: Map<String, String>
): List<DownloadSubtitle> {
    val attribute = Regex("""([A-Z0-9-]+)=("[^"]*"|[^,]*)""")
    return lines.filter { it.startsWith("#EXT-X-MEDIA:") }.mapNotNull { line ->
        val attrs = attribute.findAll(line).associate { it.groupValues[1] to it.groupValues[2].trim('"') }
        if (attrs["TYPE"] != "SUBTITLES" || attrs["GROUP-ID"] != group) return@mapNotNull null
        val url = attrs["URI"]?.let { base.resolve(it) } ?: return@mapNotNull null
        DownloadSubtitle(Input(url.toString(), headers), attrs["NAME"] ?: attrs["LANGUAGE"].orEmpty(),
            attrs["DEFAULT"] == "YES")
    }.distinctBy { it.input.url }
}

// Only the request order changes. The playlists retain their original order.
internal fun <T : Any> interleaveTracks(groups: List<List<T>>): List<T> = buildList {
    val longest = groups.maxOfOrNull { it.size } ?: 0
    repeat(longest) { index ->
        groups.forEach { track -> track.getOrNull(index)?.let { add(it) } }
    }
}

internal fun segmentConcurrency(unmetered: Boolean) = if (unmetered) 8 else 4
