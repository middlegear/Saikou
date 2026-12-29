package ani.saikou.download.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.util.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.saikou.R
import ani.saikou.download.DownloadFilter
import ani.saikou.download.MediaTypeTab
import ani.saikou.download.ui.LocalDownloadMotion
import kotlin.math.roundToInt

internal val downloadCardColor: Color
    @Composable
    get() = androidx.compose.ui.res.colorResource(R.color.nav_bg)

internal val downloadMutedTextColor: Color
    @Composable
    get() = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.74f)

@Composable
internal fun DownloadsBack(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = Color.Transparent,
        modifier = modifier.size(64.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(R.drawable.ic_round_arrow_back_ios_new_24),
                contentDescription = stringResource(R.string.torrent_back_button_desc),
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.onBackground
            )
        }
    }
}

@Composable
fun DownloadsTopBar(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DownloadsBack(onBackClick)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.downloads),
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Normal),
                color = colors.onBackground,
                modifier = Modifier.weight(1f)
            )

            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(colors.primary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.DownloadForOffline,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(34.dp)
                )
            }
        }
    }
}

@Composable
fun MediaTypeSwitcher(
    selectedTab: MediaTypeTab,
    animeCount: Int,
    mangaCount: Int,
    novelCount: Int?,
    onTabSelected: (MediaTypeTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val motion = LocalDownloadMotion.current
    val tabs = MediaTypeTab.entries.filter { it != MediaTypeTab.NOVELS || novelCount != null }
    val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)
    val position by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = tween(motion.normal, easing = FastOutSlowInEasing),
        label = "Media tab"
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(downloadCardColor)
            .padding(4.dp)
    ) {
        Box(Modifier.matchParentSize()) {
            Box(
                Modifier
                    .fillMaxWidth(1f / tabs.size)
                    .fillMaxHeight()
                    .layout { measurable, constraints ->
                        val indicator = measurable.measure(constraints)
                        layout(indicator.width, indicator.height) {
                            indicator.placeRelative((position * indicator.width).roundToInt(), 0)
                        }
                    }
                    .background(colors.secondary, RoundedCornerShape(14.dp))
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .selectableGroup()
                .height(IntrinsicSize.Min)
        ) {
            tabs.forEach { tab ->
                val selected = selectedTab == tab
                val labelColor by animateColorAsState(
                    if (selected) colors.onSecondary else downloadMutedTextColor,
                    tween(motion.short),
                    label = "Media label"
                )
                val badgeBg by animateColorAsState(
                    if (selected) colors.onSecondary.copy(alpha = 0.10f)
                    else colors.onBackground.copy(alpha = 0.08f),
                    tween(motion.short),
                    label = "Media badge bg"
                )
                val (labelRes, count) = when (tab) {
                    MediaTypeTab.ANIME -> R.string.anime to animeCount
                    MediaTypeTab.MANGA -> R.string.manga to mangaCount
                    MediaTypeTab.NOVELS -> R.string.downloads_novels to (novelCount ?: 0)
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .selectable(selected, role = Role.Tab) { onTabSelected(tab) }
                        .padding(vertical = 8.dp, horizontal = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = labelColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(badgeBg)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = count.toString(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = labelColor,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DownloadFilterRow(
    selectedFilter: DownloadFilter,
    downloadingCount: Int,
    queuedCount: Int,
    onFilterSelected: (DownloadFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val motion = LocalDownloadMotion.current
    val duration = motion.short
    val position by animateFloatAsState(
        if (selectedFilter == DownloadFilter.QUEUED) 1f else 0f,
        tween(motion.normal, easing = FastOutSlowInEasing),
        label = "Queue indicator"
    )
    Layout(
        modifier = modifier.horizontalScroll(rememberScrollState()).selectableGroup(),
        content = {
            DownloadFilter.entries.forEach { filter ->
                val selected = filter == selectedFilter
                val downloading = filter == DownloadFilter.DOWNLOADING
                val count = if (downloading) downloadingCount else queuedCount
                val text = stringResource(if (downloading) R.string.downloads_running else R.string.downloads_waiting)
                val tint by animateColorAsState(
                    if (selected) colors.onSurface else downloadMutedTextColor,
                    tween(duration),
                    label = "Queue filter"
                )
                val badgeBg by animateColorAsState(
                    if (selected) colors.primary.copy(alpha = 0.16f) else colors.onBackground.copy(alpha = 0.08f),
                    tween(duration),
                    label = "Queue badge"
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .selectable(selected, role = Role.Tab) { onFilterSelected(filter) }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = tint,
                        maxLines = 1
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(badgeBg)
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = count.toString(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = tint
                        )
                    }
                }
            }
            Box(Modifier.background(colors.primary, RoundedCornerShape(2.dp)))
        }
    ) { children, constraints ->
        // Follow the actual label widths, including localized text and changing counts.
        val running = children[0].measure(constraints.copy(minWidth = 0))
        val queued = children[1].measure(constraints.copy(minWidth = 0))
        val queuedStart = running.width + 20.dp.roundToPx()
        val lineWidth = lerp(running.width, queued.width, position)
        val line = children[2].measure(Constraints.fixed(lineWidth, 3.dp.roundToPx()))
        val height = maxOf(running.height, queued.height)
        layout(maxOf(constraints.minWidth, queuedStart + queued.width), height + line.height) {
            running.placeRelative(0, 0)
            queued.placeRelative(queuedStart, 0)
            line.placeRelative(lerp(0, queuedStart, position), height)
        }
    }
}
