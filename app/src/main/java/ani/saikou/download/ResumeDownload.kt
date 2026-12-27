package ani.saikou.download

import ani.saikou.defaultHeaders
import ani.saikou.okHttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okio.ByteString.Companion.encodeUtf8
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

// Keep content selectors but allow a CDN to renew its signed URL.
internal fun resourceIdentity(url: String): String {
    val parsed = url.toHttpUrlOrNull() ?: return url
    val builder = parsed.newBuilder().fragment(null)
    for (key in parsed.queryParameterNames) {
        if (key.lowercase() in setOf("expires", "signature", "token", "policy", "key-pair-id", "hdnts") ||
            key.startsWith("x-amz-", true)) builder.removeAllQueryParameters(key)
    }
    return builder.build().toString()
}

internal fun Download.prepareWorkspace(resources: List<String>, hls: Boolean = false) {
    val fingerprint = (if (hls) "hls:" else "") + resources.joinToString("\u0000").encodeUtf8().sha256().hex()
    val marker = File(workspace, "manifest")
    if (marker.isFile && marker.readText() == fingerprint) return
    check(!workspace.exists() || workspace.deleteRecursively())
    if (manga && partial.exists()) check(partial.deleteRecursively())
    check(workspace.mkdirs())
    marker.writeText(fingerprint)
    Downloads.reportProgress(id, 0f, reset = true)
}

private val directClient by lazy {
    okHttpClient.newBuilder().cache(null).callTimeout(0, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS).build()
}

// A null result means the server returned an HLS playlist at an extensionless URL.
internal suspend fun prepareDirect(item: Download, stream: Stream, torrent: TorrentSource? = null): Stream? {
    val inputs = listOf(stream.video) + stream.audio
    // DASH manifests must be resolved by FFmpeg, not treated as standalone files.
    if (inputs.any { it.url.substringBefore('?').endsWith(".mpd", true) }) return stream
    val manifest = File(item.workspace, "manifest")
    if (manifest.isFile && manifest.readText().startsWith("hls:")) return null
    item.prepareWorkspace(inputs.mapIndexed { index, input ->
        if (index == 0 && torrent != null) torrent.identity else resourceIdentity(input.url)
    })
    val local = inputs.mapIndexed { index, input ->
        val file = File(item.workspace, "input$index.media")
        if (!file.isFile) {
            if (!fetchFile(item, input, file, index, inputs.size, torrent?.takeIf { index == 0 })) return null
        }
        Downloads.reportProgress(item.id, (index + 1f) / inputs.size)
        Input(file.absolutePath, emptyMap())
    }
    return stream.copy(video = local.first(), audio = local.drop(1))
}

private suspend fun fetchFile(
    item: Download, input: Input, file: File, index: Int, count: Int, torrent: TorrentSource?
): Boolean {
    val partial = File(file.path + ".tmp")
    val metadata = File(file.path + ".range")
    val saved = if (metadata.isFile) metadata.readLines() else emptyList()
    val expected = saved.firstOrNull()?.toLongOrNull() ?: -1L
    val validator = saved.getOrNull(1).orEmpty()
    var offset = partial.length().takeIf { it in 1L until expected && (validator.isNotBlank() || torrent?.size == expected) } ?: 0L
    while (true) {
        currentCoroutineContext().ensureActive()
        if (item !in Downloads.items.value) throw IOException("Stopped")
        val request = Request.Builder().url(input.url)
        (defaultHeaders + input.headers).forEach { (key, value) -> request.header(key, value) }
        request.header("Accept-Encoding", "identity").removeHeader("Range").removeHeader("If-Range")
        if (offset > 0) {
            request.header("Range", "bytes=$offset-")
            if (validator.isNotBlank() && torrent == null) request.header("If-Range", validator)
        }
        val call = directClient.newCall(request.build())
        // A peer stall can block read() even after the user pauses or cancels.
        val stop = CoroutineScope(currentCoroutineContext()).launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                Downloads.items.first { item !in it }
            } finally {
                call.cancel()
            }
        }
        try {
            call.execute().use { response ->
                if (response.code == 416 && offset > 0) {
                    offset = 0
                    return@use
                }
                val append = response.code == 206
                if (!append && response.code != 200) throw HlsDownload.HttpError(response.code)
                if (!append && index == 0 && response.peekBody(64).string().trimStart().startsWith("#EXTM3U")) {
                    return false
                }
                val total = torrent?.size ?: if (append) expected else response.body.contentLength()
                if (torrent != null && response.body.contentLength() >= 0 &&
                    response.body.contentLength() != total - (if (append) offset else 0L)) {
                    throw TorrentDownloadError("Unexpected torrent file length")
                }
                val tag = response.header("ETag")?.takeIf { it.startsWith('"') }
                    ?: response.header("Last-Modified").orEmpty()
                if (append) {
                    if (offset == 0L || response.header("Content-Range") != "bytes $offset-${expected - 1}/$expected" ||
                        (torrent == null && tag.isNotEmpty() && tag != validator)) {
                        if (offset == 0L) throw IOException("Unexpected partial response")
                        offset = 0
                        return@use
                    }
                } else {
                    offset = 0
                    // Truncate before publishing a new validator so old bytes can never be appended.
                    FileOutputStream(partial).close()
                    metadata.writeText("$total\n$tag")
                }
                fun report(reset: Boolean = false) {
                    val fraction = if (total > 0) offset.toFloat() / total else 0f
                    Downloads.reportProgress(item.id, (index + fraction) / count, reset)
                }
                report(reset = true)
                val source = response.body.byteStream()
                val buffer = ByteArray(128 * 1024)
                FileOutputStream(partial, append).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        if (item !in Downloads.items.value) throw IOException("Stopped")
                        val bytes = source.read(buffer)
                        if (bytes < 0) break
                        output.write(buffer, 0, bytes)
                        offset += bytes
                        report()
                    }
                }
                if (offset == 0L || (total >= 0 && offset != total)) throw IOException("Incomplete file")
                check(partial.renameTo(file))
                metadata.delete()
                return true
            }
        } finally {
            stop.cancel()
        }
    }
}
