package ani.saikou.download

import android.text.format.Formatter
import android.view.LayoutInflater
import android.widget.ImageView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.rotate
import ani.saikou.download.ui.LocalDownloadMotion
import ani.saikou.download.ui.itemMotion
import ani.saikou.download.ui.components.DownloadsBack
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.isVisible
import ani.saikou.R
import ani.saikou.databinding.ItemChapterListBinding
import ani.saikou.databinding.ItemEpisodeGridBinding
import ani.saikou.databinding.ItemEpisodeListBinding
import ani.saikou.media.anime.handleProgress
import ani.saikou.media.anime.mpv.ui.components.sheets.formatTimestamp
import ani.saikou.loadData
import com.bumptech.glide.Glide

@Composable
internal fun OfflineEpisodes(
    show: List<Download>,
    resumeCount: Int,
    onBack: () -> Unit,
    onOpen: (Download) -> Unit,
    onDelete: (Download) -> Unit
) {
    val motion = LocalDownloadMotion.current
    val first = show.first()
    var grid by rememberSaveable(first.mediaId) { mutableStateOf(false) }
    var reversed by rememberSaveable(first.mediaId) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val total = remember(show) { show.sumOf { if (it.bytes > 0) it.bytes else it.file.length() } }
    val entries = if (reversed) show.asReversed() else show
    Surface(Modifier.fillMaxSize(), color = colors.background) {
        Column(Modifier.safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                DownloadsBack(onBack)
                Text(context.getString(R.string.downloads), style = MaterialTheme.typography.titleSmall)
            }
            LazyVerticalGrid(
                columns = if (grid) GridCells.Adaptive(148.dp) else GridCells.Fixed(1),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        AndroidView(
                            modifier = Modifier.size(88.dp, 128.dp).clip(RoundedCornerShape(14.dp))
                                .background(colors.surfaceVariant),
                            factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
                            update = { view ->
                                Glide.with(view).load(first.poster.takeIf { it.isFile } ?: first.cover)
                                    .error(R.drawable.ic_round_download_24).into(view)
                            }
                        )
                        Column(Modifier.weight(1f).padding(start = 16.dp)) {
                            Text(first.title, style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold, maxLines = 4, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(8.dp))
                            Text("${show.size} saved · ${Formatter.formatFileSize(context, total)}",
                                color = colors.primary, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (first.manga) "Chapters" else "Episodes", Modifier.weight(1f),
                            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        if (!first.manga) {
                            IconButton(onClick = { grid = false }) {
                                Icon(Icons.AutoMirrored.Rounded.ViewList, "List",
                                    tint = if (!grid) colors.primary else colors.onSurface.copy(alpha = .55f))
                            }
                            IconButton(onClick = { grid = true }) {
                                Icon(Icons.Rounded.GridView, "Grid",
                                    tint = if (grid) colors.primary else colors.onSurface.copy(alpha = .55f))
                            }
                        }
                        IconButton(onClick = { reversed = !reversed }) {
                            val angle by animateFloatAsState(if (reversed) 180f else 0f,
                                tween(motion.short), label = "Sort order")
                            Icon(Icons.Rounded.KeyboardArrowUp, "Reverse order", Modifier.rotate(angle))
                        }
                    }
                }
                items(entries, key = { it.id }) { item ->
                    Column(itemMotion(motion)) {
                        val available = item.available
                        val open = { if (available) onOpen(item) }
                        val position = remember(item.id, resumeCount) {
                            if (item.manga) null else loadData<Long>("${item.mediaId}_${item.number}", context, false)
                                ?.takeIf { it > 0 }?.formatTimestamp()
                        }
                        key(resumeCount, item) {
                            when {
                                item.manga -> ChapterRow(item, open)
                                grid -> EpisodeGridCard(item, open)
                                else -> EpisodeListCard(item, open)
                            }
                        }
                        Row(Modifier.padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.OfflinePin, null, Modifier.size(16.dp), tint = colors.primary)
                            val size = Formatter.formatFileSize(context, item.bytes.takeIf { it > 0 } ?: item.file.length())
                            val status = when {
                                !available -> "File unavailable"
                                grid -> position?.let { "Resume $it" } ?: size
                                item.manga -> "${item.pageCount} pages · $size"
                                else -> listOfNotNull(item.quality?.let { "${it}p" }, position?.let { "Resume $it" } ?: item.server, size).joinToString(" · ")
                            }
                            Text(status, Modifier.weight(1f).padding(start = 6.dp),
                                style = MaterialTheme.typography.bodySmall, color = colors.onSurface.copy(alpha = .72f))
                            IconButton(onClick = { onDelete(item) }) {
                                Icon(Icons.Rounded.DeleteOutline, "Delete ${item.label}", Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun ImageView.loadStill(item: Download) {
    val glide = Glide.with(this)
    // Older downloads only contain the video. Glide extracts a frame on its decoder pool.
    val frame = glide.asBitmap().load(item.file).frame(30_000_000L).override(640, 384)
        .error(glide.asBitmap().load(item.poster.takeIf { it.exists() } ?: item.cover)
            .error(R.drawable.ic_round_download_24))
    if (item.still.isFile) glide.asBitmap().load(item.still).error(frame).into(this)
    else frame.into(this)
}

@Composable
private fun EpisodeListCard(item: Download, open: () -> Unit) {
    AndroidView(modifier = Modifier.fillMaxWidth(), factory = { context ->
        ItemEpisodeListBinding.inflate(LayoutInflater.from(context)).apply {
            itemEpisodeNumber.text = item.number
            itemEpisodeTitle.text = item.episodeTitle?.takeUnless { it.isBlank() || it == "null" } ?: item.label
            itemEpisodeImage.loadStill(item)
            itemEpisodeDesc.isVisible = !item.description.isNullOrBlank()
            itemEpisodeDesc.text = item.description
            itemEpisodeDesc.setOnClickListener {
                itemEpisodeDesc.maxLines = if (itemEpisodeDesc.maxLines == 3) Int.MAX_VALUE else 3
            }
            itemEpisodeThumbAudioRow.isVisible = item.sub || item.dub
            itemEpisodeSubIcon.isVisible = item.sub
            itemEpisodeDubIcon.isVisible = item.dub
            itemEpisodeFiller.isVisible = item.filler
            itemEpisodeFillerView.isVisible = item.filler
            itemEpisodeViewedCover.isVisible = item.watched
            itemEpisodeViewed.isVisible = item.watched
        }.root
    }, update = { view ->
        view.setOnClickListener { open() }
        ItemEpisodeListBinding.bind(view).apply {
            handleProgress(itemEpisodeProgressCont, itemEpisodeProgress, itemEpisodeProgressEmpty, item.mediaId, item.number)
        }
    })
}

@Composable
private fun EpisodeGridCard(item: Download, open: () -> Unit) {
    AndroidView(modifier = Modifier.fillMaxWidth().height(96.dp), factory = { context ->
        ItemEpisodeGridBinding.inflate(LayoutInflater.from(context)).apply {
            itemEpisodeImage.loadStill(item)
            itemEpisodeNumber.text = item.number
            itemEpisodeTitle.text = item.episodeTitle ?: item.label
            itemEpisodeFiller.isVisible = item.filler
            itemEpisodeFillerView.isVisible = item.filler
            itemEpisodeViewedCover.isVisible = item.watched
            itemEpisodeViewed.isVisible = item.watched
        }.root
    }, update = { view ->
        view.setOnClickListener { open() }
        ItemEpisodeGridBinding.bind(view).apply {
            handleProgress(itemEpisodeProgressCont, itemEpisodeProgress, itemEpisodeProgressEmpty, item.mediaId, item.number)
        }
    })
}

@Composable
private fun ChapterRow(item: Download, open: () -> Unit) {
    AndroidView(modifier = Modifier.fillMaxWidth(), factory = { context ->
        ItemChapterListBinding.inflate(LayoutInflater.from(context)).apply {
            itemChapterNumber.text = item.number
            itemChapterTitle.text = item.episodeTitle
            itemChapterTitle.isVisible = !item.episodeTitle.isNullOrBlank()
            chapterDownload.isVisible = false
            itemEpisodeViewedCover.isVisible = item.watched
            itemEpisodeViewed.isVisible = item.watched
        }.root
    }, update = { it.setOnClickListener { open() } })
}
