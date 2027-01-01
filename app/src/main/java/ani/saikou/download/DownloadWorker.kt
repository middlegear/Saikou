package ani.saikou.download

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import android.net.ConnectivityManager
import androidx.core.app.NotificationCompat
import androidx.work.*
import ani.saikou.R
import ani.saikou.parsers.AnimeSources
import ani.saikou.parsers.HAnimeSources
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock

class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    // OpenSSL does not use Android's trust manager. Nested HLS requests
    // need the same roots as the initial playlist.
    private val certificates by lazy {
        val trust = javax.net.ssl.TrustManagerFactory.getInstance(
            javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm()
        )
        trust.init(null as java.security.KeyStore?)
        val roots = trust.trustManagers.filterIsInstance<javax.net.ssl.X509TrustManager>()
            .first().acceptedIssuers
        check(roots.isNotEmpty())
        val file = java.io.File(applicationContext.noBackupFilesDir, "download-roots.pem")
        file.bufferedWriter().use { writer ->
            for (root in roots) {
                writer.appendLine("-----BEGIN CERTIFICATE-----")
                writer.append(android.util.Base64.encodeToString(root.encoded, android.util.Base64.DEFAULT))
                writer.appendLine("-----END CERTIFICATE-----")
            }
        }
        com.arthenica.ffmpegkit.FFmpegKitConfig.setEnvironmentVariable("SSL_CERT_FILE", file.absolutePath)
        file.absolutePath
    }

    private fun notification(active: List<Download>): ForegroundInfo {
        val context = applicationContext
        val channel = "offline-episodes"
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel, "Downloads", NotificationManager.IMPORTANCE_LOW)
        )
        val first = active.first()
        val open = PendingIntent.getActivity(context, first.tab.ordinal,
            Intent(context, DownloadsActivity::class.java).putExtra("manga", first.manga),
            PendingIntent.FLAG_IMMUTABLE)
        val byTitle = active.groupBy { it.title }.mapValues { (_, items) ->
            items.joinToString(", ") { it.label }
        }
        val downloading = context.getString(R.string.downloading)
        val notification = NotificationCompat.Builder(context, channel)
            .setContentTitle(byTitle.keys.joinToString(", "))
            .apply {
                if (byTitle.size == 1) {
                    val labels = byTitle.values.single()
                    setSubText(downloading)
                    setContentText(labels)
                    setStyle(NotificationCompat.BigTextStyle().bigText(labels))
                } else {
                    setContentText(downloading)
                    val inbox = NotificationCompat.InboxStyle().setBigContentTitle(downloading)
                    byTitle.forEach { (title, labels) -> inbox.addLine("$title · $labels") }
                    setStyle(inbox)
                }
            }
            .setOnlyAlertOnce(true).setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setSmallIcon(R.drawable.ic_round_download_24).setContentIntent(open)
            .setOngoing(true).setProgress(0, 0, true).build()
        return if (Build.VERSION.SDK_INT >= 29)
            ForegroundInfo(7241, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(7241, notification)
    }

    private val metadataLock = Mutex()
    private val metadata = mutableMapOf<Int, Map<String, ani.saikou.media.anime.Episode>>()

    private class IdleInterruption(cause: Exception) : Exception(cause)

    override suspend fun doWork(): Result = try {
        Downloads.workerLock.withLock { runQueue() }
    } catch (_: IdleInterruption) {
        // Leave unfinished items queued. WorkManager backs off until it can run again.
        Result.retry()
    }

    private suspend fun runQueue(): Result = withContext(Dispatchers.IO) {
        Downloads.load(applicationContext)
        val first = Downloads.items.value.firstOrNull { it.state == "Queued" } ?: return@withContext Result.success()
        try {
            setForeground(notification(listOf(first)))
        } catch (e: IllegalStateException) {
            ensureActive()
            android.util.Log.w("SaikouDownloads", "Foreground download start deferred", e)
            return@withContext Result.retry()
        }
        val unmetered = !applicationContext.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
        val limit = if (unmetered) 4 else 2
        val segmentLimit = segmentConcurrency(unmetered)
        // Manga requests are paced separately by MangaRequests.
        val slots = Semaphore(segmentLimit)
        val activeTransfers = Downloads.transfers.distinctUntilChangedBy { it.keys }
        // Track membership separately from byte progress, including when only one transfer remains.
        val updates = launch {
            combine(Downloads.items, activeTransfers) { items, running ->
                items.filter { it.state == "Queued" && it.id in running }
            }.filter { it.isNotEmpty() }.distinctUntilChanged().collect { active ->
                try {
                    setForeground(notification(active))
                } catch (e: IllegalStateException) {
                    ensureActive()
                    android.util.Log.w("SaikouDownloads", "Could not refresh download notification", e)
                }
            }
        }
        while (true) {
            ensureActive()
            // Refill free slots immediately, including items added during a running batch.
            val batch = combine(Downloads.items, activeTransfers) { items, running ->
                // Keep the chapter slot until the previous worker finishes its cleanup.
                var chapterBusy = running.values.any { it.manga }
                val next = mutableListOf<Download>()
                for (item in items) {
                    if (next.size + running.size >= limit) break
                    if (item.state != "Queued" || item.id in running) continue
                    if (item.manga && chapterBusy) continue
                    if (item.manga) chapterBusy = true
                    next.add(item)
                }
                if (next.isEmpty() && running.isNotEmpty()) null else next
            }.filterNotNull().first()
            if (batch.isEmpty()) break
            for (item in batch) {
                if (item !in Downloads.items.value) continue
                launch(start = CoroutineStart.UNDISPATCHED) {
                    Downloads.transfers.update { it + (item.id to TransferState(Downloads.checkpoint(item.id), item.manga)) }
                    try {
                        // Dispatch even when resolution is cached or a parser performs blocking I/O.
                        yield()
                        download(item, segmentLimit, slots)
                    } finally {
                        Downloads.transfers.update { it - item.id }
                    }
                }
            }
        }
        updates.cancelAndJoin()
        Result.success()
    }

    private suspend fun download(item: Download, segmentLimit: Int, slots: Semaphore) {
        val staging = item.workspace
        try {
            val folder = requireNotNull(item.file.parentFile)
            // A sibling transfer may create the shared directory between these calls.
            if (!folder.isDirectory) folder.mkdirs()
            if (!folder.isDirectory || !folder.canWrite()) {
                failed(item, "Storage unavailable")
                return
            }
            var output = item.partial
            var extension = item.extension
            if (!item.file.exists() && item.manga) {
                downloadChapter(applicationContext, item)
            } else if (!item.file.exists() && item.novel) {
                output = prepareBook(item) ?: throw TransferError("Invalid EPUB file")
            } else if (!item.file.exists()) {
                val stream = item.stream ?: resolve(item)
                if (item !in Downloads.items.value) return
                suspend fun prepare(candidate: Stream): Stream {
                    val downloader = HlsDownload(item, staging, segmentLimit, slots)
                    val prepared = when {
                        candidate.video.url.startsWith("magnet:", true) ->
                            prepareTorrent(applicationContext, item, candidate)
                        candidate.hls || candidate.video.url.contains(".m3u8", true) ->
                            downloader.prepare(candidate)
                        else -> prepareDirect(item, candidate) ?: downloader.prepare(candidate)
                    }
                    return downloader.prepareSubtitles(prepared)
                }
                val local = try {
                    prepare(stream)
                } catch (e: HlsDownload.HttpError) {
                    // A persisted signed URL can expire while the app is stopped.
                    if (stream.video.url.startsWith("magnet:", true) || item.stream == null || item.link == null || e.status !in listOf(401, 403, 404, 410)) throw e
                    if (item !in Downloads.items.value) return
                    val fresh = resolve(item)
                    if (fresh == stream) throw e
                    prepare(fresh)
                }
                if (item !in Downloads.items.value) return
                // Keep the native container and all embedded tracks without a second full-size copy.
                val input = java.io.File(local.video.url)
                val native = if ((item.torrentio || stream.video.url.startsWith("magnet:", true)) &&
                    local.audio.isEmpty() && local.tracks.isEmpty() && input.parentFile == staging) {
                    input.containerExtension()
                } else null
                if (native != null) {
                    output = input
                    extension = native
                } else {
                    transfer(item, local, staging)
                }
                currentCoroutineContext().ensureActive()
            }
            currentCoroutineContext().ensureActive()
            if (item !in Downloads.items.value) return
            val enriched = if (item.needsEpisodeMetadata) {
                val details = metadataLock.withLock {
                    metadata.getOrPut(item.mediaId) {
                        ani.saikou.others.TheMovieDatabase.getEpisodeDetails(item.mediaId).orEmpty()
                    }
                }
                item.withEpisodeDetails(details)
            } else item
            if (!item.novel) cacheArtwork(applicationContext, enriched)
            Downloads.finish(applicationContext, item, enriched.copy(extension = extension), output)
            val saved = Downloads.items.value.find { it.id == item.id && it.ready }
            if (saved != null) {
                item.workspace.deleteRecursively()
                if (!saved.novel) DownloadCompletionNotifications.show(applicationContext, saved)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            val power = applicationContext.getSystemService(PowerManager::class.java)
            if (power?.isDeviceIdleMode == true && !power.isIgnoringBatteryOptimizations(applicationContext.packageName)
                && e is java.io.IOException && e !is java.io.FileNotFoundException
                && e !is HlsDownload.HttpError && e !is javax.net.ssl.SSLException
            ) {
                throw IdleInterruption(e)
            }
            val reason = when (e) {
                is TransferError, is TorrentDownloadError, is MangaDownloadError -> e.message!!
                is HlsDownload.HttpError -> "Server returned ${e.status}"
                is javax.net.ssl.SSLException -> "Certificate verification failed"
                is java.io.IOException -> "Check connection or storage"
                else -> "Server or quality unavailable"
            }
            android.util.Log.w("SaikouDownloads", "$reason (${e.javaClass.simpleName})")
            failed(item, reason)
        } catch (e: LinkageError) {
            failed(item, "FFmpeg unavailable")
        } finally {
            if (Downloads.items.value.none { it.id == item.id && !it.ready }) {
                item.clearTemporaryFiles()
            } else if (!item.manga) {
                // FFmpeg output is regenerated from the resumable inputs.
                item.partial.delete()
            }
            if (Downloads.items.value.none { it.id == item.id }) item.still.delete()
        }
    }

    private fun failed(item: Download, state: String) {
        val retryStream = if (item.link == null || item.stream?.video?.url?.startsWith("magnet:", true) == true) item.stream else null
        Downloads.change(applicationContext, item, listOf(item.copy(state = state, stream = retryStream)))
    }

    private suspend fun resolve(item: Download): Stream {
        val sources = if (item.adult) HAnimeSources else AnimeSources
        require(sources.list.any { it.sourceId == item.source }) { "The original source for this download is unavailable" }
        val extractor = requireNotNull(sources[item.source].loadSingleVideoServer(
            item.server, requireNotNull(item.link), item.extra, false
        ))
        val video = extractor.videos.getOrNull(item.index)?.takeIf { it.quality == item.quality }
            ?: extractor.videos.first { it.quality == item.quality }
        // An expired debrid link must never silently switch the user to a P2P download.
        if (video.file.url.startsWith("magnet:", true) && item.stream?.video?.url?.startsWith("magnet:", true) != true) {
            throw TransferError("Direct link unavailable. Select a torrent to download via P2P.")
        }
        return extractor.stream(video)
    }

    private class TransferError(reason: String) : Exception(reason)

    private suspend fun transfer(item: Download, stream: Stream, staging: java.io.File) {
        val done = CompletableDeferred<Boolean>()
        val session = FFmpegKit.executeWithArgumentsAsync(arguments(stream, item.partial.absolutePath, certificates, staging)) {
            done.complete(ReturnCode.isSuccess(it.getReturnCode()))
        }
        try {
            while (!done.isCompleted) {
                if (item !in Downloads.items.value) return
                delay(400)
            }
            if (!done.await()) {
                val errors = session.getAllLogsAsString().lowercase()
                throw TransferError(when {
                    "certificate verify" in errors -> "Certificate verification failed"
                    "no space" in errors -> "Storage full"
                    "permission denied" in errors -> "Storage access denied"
                    "403" in errors || "401" in errors -> "Server denied access"
                    "404" in errors -> "Stream expired"
                    "timed out" in errors -> "Connection timed out"
                    else -> "Could not save stream"
                })
            }
        } finally {
            if (!done.isCompleted) {
                FFmpegKit.cancel(session.getSessionId())
                withContext(NonCancellable) { withTimeoutOrNull(5000) { done.await() } }
            }
        }
    }
}

internal fun arguments(stream: Stream, output: String, certificates: String, staging: java.io.File): Array<String> = buildList {
    addAll(listOf("-nostdin", "-y", "-loglevel", "error"))
    fun input(input: Input) {
        if (java.io.File(input.url).parentFile == staging) {
            addAll(listOf("-protocol_whitelist", "file,crypto"))
            if (input.url.endsWith(".m3u8")) addAll(listOf("-allowed_extensions", "ALL"))
            addAll(listOf("-i", input.url))
            return
        }
        require(input.url.startsWith("https://") || input.url.startsWith("http://"))
        addAll(listOf("-protocol_whitelist", "http,https,tcp,tls,crypto", "-rw_timeout", "30000000"))
        if (input.url.startsWith("https://")) {
            addAll(listOf("-tls_verify", "1", "-ca_file", certificates))
        }
        if (input.headers.isNotEmpty()) {
            val headers = input.headers.entries.joinToString("") { (key, value) ->
                require((key + value).none { it == '\r' || it == '\n' })
                "$key: $value\r\n"
            }
            addAll(listOf("-headers", headers))
        }
        addAll(listOf("-i", input.url))
    }
    input(stream.video)
    stream.audio.forEach { input(it) }
    val tracks = stream.tracks
    tracks.forEach { input(it.input) }
    addAll(listOf("-map", "0:V:0", "-map", "0:a?"))
    stream.audio.indices.forEach { addAll(listOf("-map", "${it + 1}:a:0")) }
    // Map external subtitles first so embedded tracks cannot shift their metadata indices.
    tracks.forEachIndexed { index, track ->
        addAll(listOf("-map", "${stream.audio.size + 1 + index}:s:0"))
        if (track.label.isNotBlank()) {
            addAll(listOf("-metadata:s:s:$index", "title=${track.label}"))
        }
        addAll(listOf("-disposition:s:$index", if (track.isDefault) "default" else "0"))
    }
    addAll(listOf("-map", "0:s?", "-map", "0:t?"))
    addAll(listOf("-c", "copy", "-f", "matroska", output))
}.toTypedArray()
