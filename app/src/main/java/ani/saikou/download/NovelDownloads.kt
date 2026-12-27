package ani.saikou.download

import android.content.Context
import ani.saikou.R
import ani.saikou.parsers.Book
import ani.saikou.toast
import java.io.File
import java.util.zip.ZipFile
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal fun downloadBook(context: Context, book: Book, position: Int, series: String) {
    val file = book.links.getOrNull(position) ?: return
    if (file.url.toHttpUrlOrNull() == null) {
        toast(context.getString(R.string.invalid_url))
        return
    }
    val item = Download(
        mediaId = -1, title = series, adult = false, number = book.name,
        source = -1, server = "EPUB", quality = null, index = position,
        link = null, extra = null, directory = File(context.filesDir, "novels").absolutePath,
        stream = Stream(Input(file.url, file.headers), emptyList(), null), extension = "epub"
    )
    Downloads.load(context)
    val prior = Downloads.items.value.find { it.key == item.key }
    when {
        prior?.ready == true && prior.available -> toast("Already saved in Downloads")
        prior?.state == "Paused" -> toast("Resume this book in Downloads")
        prior?.state == "Queued" -> toast("Already queued")
        else -> {
            Downloads.change(context, prior, listOf(item))
            toast(context.getString(R.string.started_downloading, book.name))
        }
    }
}

internal suspend fun prepareBook(item: Download): File? {
    val local = prepareDirect(item, requireNotNull(item.stream)) ?: return null
    val file = File(local.video.url)
    if (file.parentFile != item.workspace) return null
    // Some mirrors return an HTML landing page with a successful HTTP status.
    val valid = try {
        ZipFile(file).use { it.getEntry("META-INF/container.xml") != null }
    } catch (_: java.util.zip.ZipException) {
        false
    }
    if (!valid) file.delete()
    return file.takeIf { valid }
}
