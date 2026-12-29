package ani.saikou.download

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.saikou.R
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import ani.saikou.download.ui.LibrarySelectionBar
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import ani.saikou.download.ui.LocalDownloadMotion
import ani.saikou.download.ui.components.DownloadsBack
import ani.saikou.download.ui.components.downloadCardColor
import ani.saikou.download.ui.components.downloadMutedTextColor
import ani.saikou.loadData
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ani.saikou.media.anime.mpv.ui.components.sheets.formatTimestamp
import androidx.compose.ui.layout.ContentScale
import com.bumptech.glide.Priority
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage

@Composable
internal fun OfflineEpisodes(
    show: List<Download>,
    sizes: Map<String, String>,
    total: String,
    resumeCount: Int,
    onBack: () -> Unit,
    onShowAll: () -> Unit,
    onOpen: (Download) -> Unit,
    onDeleteSelection: (List<Download>) -> Unit,
    onDelete: (Download) -> Unit
) {
    val motion = LocalDownloadMotion.current
    val first = show.first()
    var selection by remember(first.mediaId, first.manga) { mutableStateOf(emptySet<String>()) }
    val selecting = selection.isNotEmpty()
    fun toggle(id: String) {
        selection = if (id in selection) selection - id else selection + id
    }
    BackHandler(enabled = selecting) { selection = emptySet() }
    var grid by rememberSaveable(first.mediaId) { mutableStateOf(false) }
    var reversed by rememberSaveable(first.mediaId) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val history by produceState<Map<String, Playback>>(emptyMap(), show, resumeCount) {
        value = withContext(Dispatchers.IO) {
            show.associateBy({ it.id }) { item ->
                val id = "${item.mediaId}_${item.number}"
                when {
                    !item.available -> Playback(false)
                    item.manga -> Playback(true)
                    else -> Playback(true, loadData<Long>(id, context, false),
                        loadData<Long>("${id}_max", context, false), item.still.isFile)
                }
            }
        }
    }
    val state = rememberLazyGridState()
    val entries = if (reversed) show.asReversed() else show
    val cardColor = downloadCardColor

    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            state = state,
            columns = if (grid) GridCells.Adaptive(152.dp) else GridCells.Fixed(1),
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = if (selecting) 96.dp else 32.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Chevron back icon only, scrolls away with content
            item(key = "back", span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DownloadsBack(onClick = { if (selecting) selection = emptySet() else onBack() })
                }
            }

            // Hero card with poster and summary metadata
            item(span = { GridItemSpan(maxLineSpan) }) {
                    Surface(
                        onClick = onShowAll,
                        enabled = !selecting,
                        shape = RoundedCornerShape(18.dp),
                        color = cardColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = colors.onBackground.copy(alpha = 0.08f),
                                shadowElevation = 4.dp,
                                modifier = Modifier.size(84.dp, 122.dp)
                            ) {
                                DownloadArtwork(first, Modifier.fillMaxSize())
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 14.dp)
                            ) {
                                Text(
                                    text = first.title,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = colors.onBackground,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    MetadataPill(
                                        text = "${show.size} saved",
                                        containerColor = colors.secondary.copy(alpha = 0.22f),
                                        contentColor = colors.onSurface
                                    )
                                    MetadataPill(
                                        text = total,
                                        containerColor = colors.onBackground.copy(alpha = 0.08f),
                                        contentColor = downloadMutedTextColor
                                    )
                                }
                            }
                        }
                    }
                }

                // Section header with segmented view toggle & sort button
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (first.manga) "Chapters" else "Episodes",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = colors.onBackground,
                            modifier = Modifier.weight(1f)
                        )
                        if (!first.manga) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = cardColor
                            ) {
                                Row(modifier = Modifier.padding(3.dp)) {
                                    val listTint by animateColorAsState(
                                        if (!grid) colors.onSecondary else downloadMutedTextColor,
                                        tween(motion.short),
                                        label = "List toggle tint"
                                    )
                                    val gridTint by animateColorAsState(
                                        if (grid) colors.onSecondary else downloadMutedTextColor,
                                        tween(motion.short),
                                        label = "Grid toggle tint"
                                    )
                                    Surface(
                                        onClick = { grid = false },
                                        shape = RoundedCornerShape(9.dp),
                                        color = if (!grid) colors.secondary else Color.Transparent,
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                Icons.AutoMirrored.Rounded.ViewList,
                                                contentDescription = "List",
                                                tint = listTint,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    Surface(
                                        onClick = { grid = true },
                                        shape = RoundedCornerShape(9.dp),
                                        color = if (grid) colors.secondary else Color.Transparent,
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                Icons.Rounded.GridView,
                                                contentDescription = "Grid",
                                                tint = gridTint,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                        }
                        Surface(
                            onClick = { reversed = !reversed },
                            shape = RoundedCornerShape(12.dp),
                            color = cardColor,
                            modifier = Modifier.size(40.dp)
                        ) {
                            val angle by animateFloatAsState(
                                if (reversed) 180f else 0f,
                                tween(motion.short),
                                label = "Sort order"
                            )
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.KeyboardArrowUp,
                                    contentDescription = "Reverse order",
                                    tint = colors.onBackground,
                                    modifier = Modifier
                                        .size(22.dp)
                                        .rotate(angle)
                                )
                            }
                        }
                    }
                }

                items(entries, key = { it.id }, contentType = { if (it.manga) "chapter" else if (grid) "grid" else "list" }) { item ->
                    val checked = item.id in selection
                    val select = { toggle(item.id) }
                    val playback = history[item.id]
                    val available = playback?.available != false
                    val open: () -> Unit = {
                        if (selecting) select() else if (playback == null) {
                            scope.launch {
                                if (withContext(Dispatchers.IO) { item.available }) onOpen(item)
                            }
                        } else if (available) onOpen(item)
                    }
                    val position = playback?.current?.takeIf { it > 0 }?.formatTimestamp()
                    val size = sizes.getValue(item.id)
                    val status = when {
                        !available -> "File unavailable"
                        grid -> position?.let { "Resume $it" } ?: size
                        item.manga -> "${item.pageCount} pages · $size"
                        else -> listOfNotNull(
                            item.quality?.let { "${it}p" },
                            position?.let { "Resume $it" } ?: item.server,
                            size
                        ).joinToString(" · ")
                    }

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (checked) colors.primary.copy(alpha = 0.14f).compositeOver(cardColor) else cardColor,
                        border = if (checked) BorderStroke(2.dp, colors.primary) else null,
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .semantics { selected = checked }
                            .combinedClickable(onClick = open, onLongClick = select,
                                onLongClickLabel = stringResource(R.string.library_select))
                    ) {
                        Column {
                            when {
                                item.manga -> ChapterRow(item)
                                else -> EpisodeCard(item, playback, grid, state, selecting, select)
                            }
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = colors.onBackground.copy(alpha = 0.08f)
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (available) Icons.Rounded.OfflinePin else Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                    tint = if (available) colors.secondary else colors.error
                                )
                                Text(
                                    text = status,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(start = 6.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (available) downloadMutedTextColor else colors.error,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (selecting) {
                                    Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.size(36.dp))
                                } else IconButton(
                                    onClick = { onDelete(item) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete ${item.label}",
                                        tint = colors.onBackground.copy(alpha = 0.65f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        if (selecting) LibrarySelectionBar(
            count = selection.size,
            detail = stringResource(if (first.manga) R.string.remove_selected_chapters else R.string.remove_selected_episodes),
            onCancel = { selection = emptySet() },
            onDelete = { onDeleteSelection(show.filter { it.id in selection }) }
        )
    }
}

@Composable
private fun MetadataPill(
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(containerColor)
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum"
            ),
            color = contentColor,
            maxLines = 1
        )
    }
}

private data class Playback(val available: Boolean, val current: Long? = null, val duration: Long? = null, val hasStill: Boolean = false)

@Composable
private fun EpisodeCard(
    item: Download, playback: Playback?, grid: Boolean, state: LazyGridState, selecting: Boolean, select: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val title = item.episodeTitle?.takeUnless { it.isBlank() || it == "null" } ?: item.label
    Box(Modifier.fillMaxWidth()) {
        if (grid) {
            Box(Modifier.fillMaxWidth().height(96.dp)) {
                EpisodeImage(item, playback, state, Modifier.matchParentSize())
                Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
                    listOf(Color.Black.copy(alpha = 0.65f), Color.Black.copy(alpha = 0.12f))
                )))
                Text(item.number, Modifier.align(Alignment.BottomEnd).padding(end = 8.dp),
                    color = Color.White.copy(alpha = 0.5f), fontSize = 48.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                EpisodeTitle(title, item.filler, Color.White, 3, Modifier.align(Alignment.CenterStart).padding(horizontal = 16.dp))
            }
        } else {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.fillMaxWidth(0.51f).height(109.dp).clip(RoundedCornerShape(16.dp))) {
                        EpisodeImage(item, playback, state, Modifier.matchParentSize())
                        Text(item.number, Modifier.background(colors.onSurface, RoundedCornerShape(bottomEnd = 16.dp))
                            .padding(horizontal = 8.dp), color = colors.surface, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        if (item.sub || item.dub) {
                            Row(Modifier.align(Alignment.BottomEnd)
                                .background(colors.onSurface, RoundedCornerShape(topStart = 16.dp))
                                .padding(horizontal = 8.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (item.sub) Icon(painterResource(R.drawable.baseline_closed_caption_24), "Sub", Modifier.size(16.dp), tint = colors.surface)
                                if (item.dub) Icon(painterResource(R.drawable.baseline_mic_24), "Dub", Modifier.size(16.dp), tint = colors.surface)
                            }
                        }
                    }
                    EpisodeTitle(title, item.filler, colors.onSurface, 5, Modifier.padding(8.dp))
                }
                val description = item.description
                if (!description.isNullOrBlank()) {
                    var expanded by remember(item.id) { mutableStateOf(false) }
                    Text(description, Modifier.fillMaxWidth().combinedClickable(
                        onClick = { if (selecting) select() else expanded = !expanded },
                        onLongClick = select
                    ).padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurface.copy(alpha = 0.58f),
                        maxLines = if (expanded) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (item.filler) Box(Modifier.matchParentSize().background(colorResource(R.color.filler)))
        if (item.watched) {
            Box(Modifier.matchParentSize().background(colors.background.copy(alpha = 0.15f)))
            Icon(painterResource(R.drawable.ic_round_remove_red_eye_24), "Watched",
                Modifier.align(if (grid) Alignment.BottomStart else Alignment.TopEnd).padding(8.dp).size(20.dp))
        }
    }
}

@Composable
private fun EpisodeTitle(title: String, filler: Boolean, color: Color, lines: Int, modifier: Modifier) {
    Column(modifier) {
        if (filler) Text(stringResource(R.string.filler), color = color, style = MaterialTheme.typography.labelMedium)
        Text(title, color = color, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
            maxLines = lines, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun EpisodeImage(item: Download, playback: Playback?, state: LazyGridState, modifier: Modifier) {
    // Only start a video seek for a missing still once this row survives the fling.
    var extract by remember(item.id, playback?.hasStill) { mutableStateOf(false) }
    if (playback?.available == true && !playback.hasStill && !extract) {
        LaunchedEffect(item.id, state) {
            delay(120)
            snapshotFlow { state.isScrollInProgress }.first { !it }
            extract = true
        }
    }
    Box(modifier.background(Color.Black)) {
        if (playback != null) {
            DownloadArtwork(item, Modifier.matchParentSize(), still = playback.hasStill, frame = extract)
        }
        val duration = playback?.duration ?: 0L
        val current = playback?.current
        if (current != null && duration > 0) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(2.dp).background(Color.White.copy(alpha = 0.5f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth((current.toFloat() / duration).coerceIn(0f, 1f))
                    .background(colorResource(R.color.pink_500)))
            }
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun DownloadArtwork(item: Download, modifier: Modifier, still: Boolean = false, frame: Boolean = false) {
    val model = when {
        still -> item.still
        frame -> item.file
        else -> item.poster
    }
    GlideImage(
        model = model,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
    ) { request ->
        val cover = request.clone().load(item.cover).error(R.drawable.ic_round_download_24)
        val fallback = if (still || frame) request.clone().load(item.poster).error(cover) else cover
        if (frame) request.frame(30_000_000L).override(480, 288).priority(Priority.LOW)
        request.error(fallback)
    }
}

@Composable
private fun ChapterRow(item: Download) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth()
            .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            verticalArrangement = Arrangement.Center
        ) {
            val style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
            val color = colors.onSurface.copy(alpha = if (item.watched) 0.67f else 1f)
            Text(stringResource(R.string.chap) + stringResource(R.string.colon) + item.number,
                style = style, color = color)
            item.episodeTitle?.takeIf { it.isNotBlank() }?.let { title ->
                Text(title, style = style, color = color.copy(alpha = color.alpha * 0.66f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (item.watched) {
            Icon(painterResource(R.drawable.ic_round_remove_red_eye_24), "Read",
                Modifier.padding(start = 8.dp).size(20.dp), tint = colors.onSurface)
        }
    }
}
