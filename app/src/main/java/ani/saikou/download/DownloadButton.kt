package ani.saikou.download

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import com.google.android.material.progressindicator.CircularProgressIndicator
import ani.saikou.R
import ani.saikou.setSafeOnClickListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal val Download.deleteQuestion get() = when {
    manga -> R.string.delete_saved_chapter
    novel -> R.string.delete_saved_book
    else -> R.string.delete_saved_episode
}

internal fun Download.confirmDeletion(context: Context) {
    val dialog = AlertDialog.Builder(context, R.style.DialogTheme)
        .setTitle(deleteQuestion)
        .setNegativeButton(R.string.cancel, null)
        .setPositiveButton(R.string.delete) { _, _ -> Downloads.deleteSaved(context, this) }
        .show()
    val metrics = context.resources.displayMetrics
    val width = minOf(metrics.widthPixels * 0.9f, 380 * metrics.density).toInt()
    dialog.window?.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
    val padding = (8 * metrics.density).toInt()
    dialog.window?.decorView?.setPadding(padding, padding, padding, padding)
}

// A recycled row must stop observing its previous episode or chapter.
internal class DownloadButton(
    private val button: ImageButton,
    private val ring: CircularProgressIndicator? = null,
    private val episodeDownload: StateFlow<Download?>? = null
) : View.OnAttachStateChangeListener {
    private val downloadDescription = button.contentDescription
    private var observer: Job? = null
    private var key: Triple<MediaTypeTab, String, String>? = null
    private var saved: Download? = null
    private var canDownload = true
    private var matchesRelease: (Download) -> Boolean = { true }
    private var progressObserver: Job? = null
    private var activeId: String? = null

    init {
        button.addOnAttachStateChangeListener(this)
    }

    fun bind(
        tab: MediaTypeTab, series: String, number: String, downloadable: Boolean = true,
        matchesRelease: (Download) -> Boolean = { true },
        onDownload: (View) -> Unit
    ) {
        if (episodeDownload == null) Downloads.load(button.context)
        canDownload = downloadable
        this.matchesRelease = matchesRelease
        key = Triple(tab, series, number)
        refresh()
        button.setSafeOnClickListener { view ->
            refresh()
            if (!button.isEnabled) return@setSafeOnClickListener
            val item = saved
            if (item == null) {
                onDownload(view)
            } else {
                item.confirmDeletion(view.context)
            }
        }
    }

    private fun refresh() {
        if (episodeDownload != null) render(episodeDownload.value) else renderLibrary(Downloads.items.value)
    }

    private fun renderLibrary(items: List<Download>) {
        render(items.firstOrNull { it.key == key }?.takeIf { !it.ready || it.available })
    }

    private fun render(match: Download?) {
        val item = match?.takeIf { it.ready && matchesRelease(it) }
        if (ring != null) {
            val queued = match?.takeIf { it.state == "Queued" }
            val id = queued?.takeIf(matchesRelease)?.id
            val showAction = if (match?.ready == true) item != null else canDownload
            button.isEnabled = queued == null && showAction
            button.isVisible = id == null && showAction
            button.alpha = if (queued == null) 1f else 0.38f
            ring.isVisible = id != null
            if (id != activeId) {
                progressObserver?.cancel()
                activeId = id
                if (id != null && button.isAttachedToWindow) observeProgress(id, ring)
            }
        }
        if (saved == item) return
        saved = item
        button.setImageResource(if (item == null) R.drawable.ic_round_download_24 else R.drawable.ic_delete_download)
        button.contentDescription = if (item == null) downloadDescription else button.context.getString(R.string.delete)
    }

    private fun observeProgress(id: String, indicator: CircularProgressIndicator) {
        indicator.isIndeterminate = false
        indicator.progress = 0
        progressObserver = CoroutineScope(Dispatchers.Main.immediate).launch {
            Downloads.transfers.collect { transfers ->
                val fraction = transfers[id]?.progress ?: Downloads.checkpoint(id)
                if (fraction <= 0f) indicator.isIndeterminate = true
                else indicator.setProgressCompat((fraction.coerceIn(0f, 1f) * indicator.max).toInt(), true)
            }
        }
    }

    override fun onViewAttachedToWindow(view: View) {
        activeId = null
        observer = CoroutineScope(Dispatchers.Main.immediate).launch {
            if (episodeDownload != null) episodeDownload.collect { render(it) }
            else Downloads.items.collect { renderLibrary(it) }
        }
    }

    override fun onViewDetachedFromWindow(view: View) {
        progressObserver?.cancel()
        progressObserver = null
        observer?.cancel()
        observer = null
    }
}
