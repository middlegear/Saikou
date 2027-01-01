package ani.saikou.download

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import ani.saikou.defaultHeaders
import ani.saikou.media.Media
import ani.saikou.media.Selected
import ani.saikou.media.manga.Manga
import ani.saikou.media.manga.MangaChapter
import ani.saikou.okHttpClient
import ani.saikou.parsers.HMangaSources
import ani.saikou.parsers.MangaImage
import ani.saikou.parsers.MangaSources
import com.bumptech.glide.Glide
import com.bumptech.glide.load.model.GlideUrl
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds

fun downloadMangaChapter(activity: Activity, media: Media, ch: MangaChapter) {
    val sources = if (media.isAdult) HMangaSources else MangaSources
    val source = media.selected?.source ?: return
    val name = sources.list.firstOrNull { it.sourceId == source }?.name ?: return
    val item = Download(media.id, media.userPreferredName, media.isAdult, ch.number, source,
            name, null, 0, ch.link, null, File(activity.filesDir, "chapters").absolutePath,
            manga = true, country = media.countryOfOrigin, cover = media.cover, episodeTitle = ch.title,
            score = media.meanScore, releasing = media.status == "RELEASING",
            watched = (ch.number.toFloatOrNull() ?: Float.MAX_VALUE) <= (media.userProgress ?: -1))
    Downloads.load(activity)
    val previous = Downloads.items.value.find { it.key == item.key && it.server == item.server }
    if (previous != null && !previous.ready && previous.state != "Queued") {
        Downloads.enqueue(activity, item.copy(id = previous.id, directory = previous.directory), previous)
    } else {
        Downloads.enqueue(activity, item)
    }
}

internal class MangaDownloadError(message: String) : IOException(message)

// All chapters share one request clock, including retries and transformed images.
private object MangaRequests {
    private val lock = Mutex()
    private var nextStart = 0L
    private val cooldown = mutableMapOf<String, Long>()

    suspend fun <T> run(item: Download, host: String, block: suspend () -> T): T = lock.withLock {
        while (true) {
            currentCoroutineContext().ensureActive()
            if (item !in Downloads.items.value) throw IOException("Stopped")
            val wait = maxOf(nextStart, cooldown[host] ?: 0L) - SystemClock.elapsedRealtime()
            if (wait <= 0) break
            if (wait > 60_000L) throw MangaDownloadError("Source rate limited. Retry later.")
            delay(minOf(wait, 1000L).milliseconds)
        }
        cooldown.remove(host)
        nextStart = SystemClock.elapsedRealtime() + 3000L
        block()
    }

    // Called while holding the request lock. Retry-After can be seconds or an HTTP date.
    fun backOff(host: String, headers: okhttp3.Headers, minimumMs: Long) {
        val wait = headers["Retry-After"]?.trim()?.toLongOrNull()?.let { TimeUnit.SECONDS.toMillis(it) }
            ?: headers.getDate("Retry-After")?.let { it.time - System.currentTimeMillis() }
            ?: 0L
        val now = SystemClock.elapsedRealtime()
        cooldown[host] = now + maxOf(wait, minimumMs).coerceAtMost(Long.MAX_VALUE - now)
    }
}

private val mangaClient by lazy {
    okHttpClient.newBuilder().retryOnConnectionFailure(false).cache(null)
        .callTimeout(60, TimeUnit.SECONDS).build()
}

private suspend fun fetchPage(item: Download, image: MangaImage, page: Int, temp: File) {
    val builder = Request.Builder().url(image.url.url)
    (defaultHeaders + image.url.headers).forEach { (key, value) -> builder.header(key, value) }
    val request = builder.build()
    val host = request.url.host
    for (attempt in 1..3) {
        try {
            MangaRequests.run(item, host) {
                mangaClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        val status = response.code
                        if (status == 429 || status == 503) {
                            MangaRequests.backOff(host, response.headers, 5000L shl (attempt - 1))
                        }
                        if (status !in listOf(408, 429, 500, 502, 503, 504) || attempt == 3) {
                            throw MangaDownloadError("Page $page: HTTP $status")
                        }
                        throw IOException("Temporary HTTP error")
                    }
                    if (response.body.contentType()?.type == "text") {
                        throw MangaDownloadError("Page $page: source returned text instead of an image")
                    }
                    temp.outputStream().use { response.body.byteStream().copyTo(it) }
                }
            }
            return
        } catch (e: MangaDownloadError) {
            throw e
        } catch (e: IOException) {
            if (item !in Downloads.items.value || e is javax.net.ssl.SSLException) throw e
            if (attempt == 3) throw MangaDownloadError("Page $page: ${e.javaClass.simpleName}")
            delay(2000L shl (attempt - 1))
        }
    }
}

internal suspend fun downloadChapter(context: Context, item: Download) {
    val sources = if (item.adult) HMangaSources else MangaSources
    val index = sources.names.indexOf(item.server)
    require(index >= 0)
    val parser = sources[sources.list[index].sourceId]
    val link = requireNotNull(item.link)
    val pages = MangaRequests.run(item, Uri.parse(link).host ?: item.server) { parser.loadImages(link) }
    if (pages.isEmpty()) throw MangaDownloadError("Source returned no chapter pages")
    val dir = item.partial
    item.prepareWorkspace(pages.map { "${it.useTransformation}:${resourceIdentity(it.url.url)}" })
    check(dir.isDirectory || dir.mkdirs())
    val saved = dir.listFiles().orEmpty().filter { it.isFile && it.length() > 0 &&
        it.extension in setOf("jpg", "png", "webp", "gif", "avif") }
        .mapTo(hashSetOf()) { it.nameWithoutExtension }
    fun pageName(index: Int) = (index + 1).toString().padStart(6, '0')
    val missing = pages.indices.filter { pageName(it) !in saved }
    var completed = pages.size - missing.size
    Downloads.reportProgress(item.id, completed.toFloat() / pages.size, reset = true)
    for (page in missing) {
        val image = pages[page]
        val base = pageName(page)
        val temp = File(item.workspace, "$base.tmp")
        try {
            fetchPage(item, image, page + 1, temp)
            currentCoroutineContext().ensureActive()
            if (item !in Downloads.items.value) return
            val transformation = if (image.useTransformation) parser.getTransformation() else null
            if (transformation != null) {
                val glide = Glide.with(context)
                val target = glide.asBitmap().load(temp).transform(transformation).submit()
                try {
                    val bitmap = target.get(60, TimeUnit.SECONDS)
                    temp.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                } finally { glide.clear(target) }
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(temp.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw MangaDownloadError("Page ${page + 1}: invalid or unsupported image")
            }
            val ext = when (bounds.outMimeType) {
                "image/png" -> "png"
                "image/webp" -> "webp"
                "image/gif" -> "gif"
                "image/avif" -> "avif"
                else -> "jpg"
            }
            if (!temp.renameTo(File(dir, "$base.$ext"))) throw MangaDownloadError("Could not save page ${page + 1}")
            completed++
            Downloads.reportProgress(item.id, completed.toFloat() / pages.size)
        } finally {
            temp.delete()
        }
    }
}

internal fun cacheArtwork(context: Context, item: Download) {
    fun save(source: Input, target: File) {
        if (target.exists() || source.url.isBlank()) return
        val temporary = File(target.path + ".${item.id}.tmp")
        runCatching {
            val glide = Glide.with(context)
            val request = glide.asBitmap().load(GlideUrl(source.url) { source.headers }).submit(800, 800)
            try {
                val bitmap = request.get(8, TimeUnit.SECONDS)
                temporary.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it)) }
                temporary.renameTo(target)
            } finally { glide.clear(request) }
        }
        temporary.delete()
    }
    item.cover?.let { save(Input(it, emptyMap()), item.poster) }
    item.thumbnail?.let { save(it, item.still) }
}

internal const val OFFLINE_CHAPTER = "offline-chapter:"

internal fun offlineManga(context: Context, id: String): Media? {
    Downloads.load(context)
    val saved = Downloads.items.value.filter { it.ready && it.manga && it.available }
    val item = saved.find { it.id == id } ?: return null
    val chapters = saved.filter { it.mediaId == item.mediaId }.sortedBy { it.number.toDoubleOrNull() }
        .associateTo(linkedMapOf()) {
            it.number to MangaChapter(it.number, OFFLINE_CHAPTER + it.id, it.episodeTitle)
        }
    return Media(id = item.mediaId, name = item.title, nameRomaji = item.title,
        userPreferredName = item.title, banner = null, isAdult = item.adult, selected = Selected(),
        countryOfOrigin = item.country, manga = Manga(selectedChapter = item.number, chapters = chapters))
}

internal fun savedPages(context: Context, mediaId: Int, chapter: MangaChapter): List<MangaImage> {
    Downloads.load(context)
    val offline = chapter.link.startsWith(OFFLINE_CHAPTER)
    val item = Downloads.items.value.firstOrNull {
        it.ready && it.manga && it.mediaId == mediaId && it.number == chapter.number &&
            (!offline || chapter.link == OFFLINE_CHAPTER + it.id)
    } ?: return emptyList()
    return localPages(item)
}

private fun localPages(item: Download): List<MangaImage> {
    val pages = item.file.listFiles()?.filter { it.isFile }?.sortedBy { it.name }.orEmpty()
    if (pages.size != item.pageCount || pages.any { it.length() == 0L }) return emptyList()
    return pages.map { MangaImage(Uri.fromFile(it).toString()) }
}
