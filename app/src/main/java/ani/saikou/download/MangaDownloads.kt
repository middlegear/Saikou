package ani.saikou.download

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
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
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

fun downloadMangaChapter(activity: Activity, media: Media, ch: MangaChapter) {
    val sources = if (media.isAdult) HMangaSources else MangaSources
    val source = media.selected?.source ?: return
    val name = sources.names.getOrNull(source) ?: return
    val item = Download(media.id, media.userPreferredName, media.isAdult, ch.number, source,
            name, null, 0, ch.link, null, File(activity.filesDir, "chapters").absolutePath,
            manga = true, country = media.countryOfOrigin, cover = media.cover, episodeTitle = ch.title,
            score = media.meanScore, releasing = media.status == "RELEASING",
            watched = (ch.number.toFloatOrNull() ?: Float.MAX_VALUE) <= (media.userProgress ?: -1))
    Downloads.load(activity)
    val previous = Downloads.items.value.find { it.key == item.key && it.server == item.server }
    if (previous != null && !previous.ready && previous.state != "Queued") {
        Downloads.change(activity, previous, listOf(item.copy(id = previous.id, directory = previous.directory)))
    } else {
        Downloads.change(activity, add = listOf(item))
    }
}

internal suspend fun downloadChapter(context: Context, item: Download, slots: Semaphore) = coroutineScope {
    val sources = if (item.adult) HMangaSources else MangaSources
    val index = sources.names.indexOf(item.server)
    require(index >= 0)
    val parser = sources[index]
    val pages = parser.loadImages(requireNotNull(item.link))
    require(pages.isNotEmpty())
    val dir = item.partial
    item.prepareWorkspace(pages.map { "${it.useTransformation}:${resourceIdentity(it.url.url)}" })
    check(dir.isDirectory || dir.mkdirs())
    val saved = dir.listFiles().orEmpty().filter { it.isFile && it.length() > 0 &&
        it.extension in setOf("jpg", "png", "webp", "gif", "avif") }
        .mapTo(hashSetOf()) { it.nameWithoutExtension }
    fun pageName(index: Int) = (index + 1).toString().padStart(6, '0')
    val missing = pages.indices.filter { pageName(it) !in saved }
    val cursor = AtomicInteger()
    val completed = AtomicInteger(pages.size - missing.size)
    Downloads.reportProgress(item.id, completed.get().toFloat() / pages.size, reset = true)
    repeat(minOf(4, missing.size)) {
        launch(Dispatchers.IO) {
            while (true) {
                ensureActive()
                if (item !in Downloads.items.value) return@launch
                val page = missing.getOrNull(cursor.getAndIncrement()) ?: break
                val image = pages[page]
                slots.withPermit {
                    val url = image.url
                    val base = pageName(page)
                    val temp = File(item.workspace, "$base.tmp")
                    val transformation = if (image.useTransformation) parser.getTransformation() else null
                    if (transformation != null) {
                        val target = Glide.with(context).asBitmap()
                            .load(GlideUrl(url.url) { url.headers }).transform(transformation).submit()
                        try {
                            val bitmap = target.get(60, TimeUnit.SECONDS)
                            temp.outputStream().use {
                                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                            }
                            check(temp.renameTo(File(dir, "$base.png")))
                        } finally { Glide.with(context).clear(target) }
                    } else {
                        val request = Request.Builder().url(url.url)
                        (defaultHeaders + url.headers).forEach { (key, value) -> request.header(key, value) }
                        for (attempt in 1..3) {
                            try {
                                okHttpClient.newCall(request.build()).execute().use { response ->
                                    if (!response.isSuccessful) throw HlsDownload.HttpError(response.code)
                                    temp.outputStream().use { response.body.byteStream().copyTo(it) }
                                }
                                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                BitmapFactory.decodeFile(temp.path, bounds)
                                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Invalid page")
                                val ext = when (bounds.outMimeType) {
                                    "image/png" -> "png"
                                    "image/webp" -> "webp"
                                    "image/gif" -> "gif"
                                    "image/avif" -> "avif"
                                    else -> "jpg"
                                }
                                check(temp.renameTo(File(dir, "$base.$ext")))
                                break
                            } catch (e: IOException) {
                                if (attempt == 3) throw e
                                delay(400L * attempt)
                            }
                        }
                    }
                }
                val progress = completed.incrementAndGet().toFloat() / pages.size
                Downloads.reportProgress(item.id, progress)
            }
        }
    }
    if (completed.get() != pages.size) throw IOException("Incomplete chapter")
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

internal fun localPages(link: String): List<MangaImage> {
    val item = Downloads.items.value.firstOrNull {
        it.ready && it.manga && link == OFFLINE_CHAPTER + it.id
    } ?: return emptyList()
    val pages = item.file.listFiles()?.filter { it.isFile }?.sortedBy { it.name }.orEmpty()
    if (pages.size != item.pageCount) return emptyList()
    return pages.map { MangaImage(Uri.fromFile(it).toString()) }
}
