package ani.saikou.download.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import ani.saikou.R
import ani.saikou.download.DownloadFilter
import ani.saikou.download.MediaTypeTab
import ani.saikou.download.ui.LocalDownloadMotion
import kotlin.math.roundToInt

@Composable
internal fun DownloadsBack(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick, modifier.size(64.dp)) {
        Icon(painterResource(R.drawable.ic_round_arrow_back_ios_new_24),
            stringResource(R.string.torrent_back_button_desc), Modifier.size(32.dp),
            tint = MaterialTheme.colorScheme.onBackground)
    }
}

@Composable
fun DownloadsTopBar(onBackClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DownloadsBack(onBackClick, Modifier.offset(x = (-16).dp))
        Text(stringResource(R.string.downloads), style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
fun MediaTypeSwitcher(
    selectedTab: MediaTypeTab,
    animeCount: Int,
    mangaCount: Int,
    novelCount: Int?,
    onTabSelected: (MediaTypeTab) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val motion = LocalDownloadMotion.current
    val tabs = MediaTypeTab.entries.filter { it != MediaTypeTab.NOVELS || novelCount != null }
    val position by animateFloatAsState(selectedTab.ordinal.toFloat(), tween(motion.normal), label = "Media tab")
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
        .background(colorResource(R.color.nav_bg)).padding(4.dp)) {
        Box(Modifier.matchParentSize()) {
            Box(Modifier.fillMaxWidth(1f / tabs.size).fillMaxHeight()
                .layout { measurable, constraints ->
                    val indicator = measurable.measure(constraints)
                    layout(indicator.width, indicator.height) {
                        indicator.placeRelative((position * indicator.width).roundToInt(), 0)
                    }
                }
                .background(colors.primary, RoundedCornerShape(14.dp)))
        }
        Row(Modifier.fillMaxWidth().selectableGroup().height(IntrinsicSize.Min)) {
            tabs.forEach { tab ->
                val selected = selectedTab == tab
                val color by animateColorAsState(
                    if (selected) colors.onPrimary else colors.onBackground,
                    tween(motion.short), label = "Media label"
                )
                val (label, count) = when (tab) {
                    MediaTypeTab.ANIME -> R.string.anime to animeCount
                    MediaTypeTab.MANGA -> R.string.manga to mangaCount
                    MediaTypeTab.NOVELS -> R.string.downloads_novels to novelCount
                }
                val title = stringResource(label)
                Box(Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .selectable(selected, role = Role.Tab) { onTabSelected(tab) }
                    .padding(vertical = 10.dp, horizontal = 4.dp), contentAlignment = Alignment.Center) {
                    Text("$title ($count)",
                        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = color)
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
    onFilterSelected: (DownloadFilter) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val duration = LocalDownloadMotion.current.short
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        DownloadFilter.entries.forEach { filter ->
            val selected = filter == selectedFilter
            val downloading = filter == DownloadFilter.DOWNLOADING
            val count = if (downloading) downloadingCount else queuedCount
            val text = stringResource(if (downloading) R.string.downloads_running else R.string.downloads_waiting)
            val tint by animateColorAsState(if (selected) colors.primary else colors.onSurface.copy(alpha = .65f),
                tween(duration), label = "Queue filter")
            val underline by animateFloatAsState(if (selected) 1f else 0f, tween(duration), label = "Underline")
            Column(Modifier.width(IntrinsicSize.Max).clip(RoundedCornerShape(6.dp))
                .selectable(selected, role = Role.Tab) { onFilterSelected(filter) }) {
                Text("$text ($count)", Modifier.padding(vertical = 13.dp),
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = tint)
                Box(Modifier.fillMaxWidth(underline).height(3.dp).background(colors.primary, RoundedCornerShape(2.dp)))
            }
        }
    }
}
