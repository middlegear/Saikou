package ani.saikou.download.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import ani.saikou.download.Downloads
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.mapNotNull
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.saikou.download.ActiveDownloadItem
import ani.saikou.download.ui.LocalDownloadMotion
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.bumptech.glide.load.engine.DiskCacheStrategy

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun ActiveDownloadCard(
    item: ActiveDownloadItem,
    onTogglePause: (String) -> Unit,
    onCancel: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val motion = LocalDownloadMotion.current
    val fraction = if (item.active) {
        remember(item.id) {
            Downloads.transfers.mapNotNull { it[item.id]?.progress }
                .distinctUntilChangedBy { if (it == 0f) -1 else (it * 100).toInt() }
        }.collectAsState(initial = item.progress).value
    } else item.progress
    val status = if (item.active && fraction >= 1f) "Saving" else item.status
    val progress by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = tween(motion.normal.coerceAtLeast(1), easing = FastOutSlowInEasing),
        label = "Download progress"
    )
    val accentColor = when {
        item.failed -> colors.error
        item.isPaused -> colors.secondary
        else -> colors.primary
    }
    val statusDotColor = when {
        item.failed -> colors.error
        item.isPaused -> colors.onBackground.copy(alpha = 0.45f)
        item.active -> colors.primary
        else -> colors.secondary
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = downloadCardColor,
        border = if (item.failed) BorderStroke(1.dp, colors.error.copy(alpha = 0.4f)) else null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp, 72.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.onBackground.copy(alpha = 0.08f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.DownloadForOffline,
                    contentDescription = null,
                    tint = colors.onBackground.copy(alpha = 0.25f),
                    modifier = Modifier.size(22.dp)
                )
                if (item.thumbnailUrl.isNotBlank()) {
                    GlideImage(
                        model = item.thumbnailUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    ) { requestBuilder ->
                        requestBuilder.diskCacheStrategy(DiskCacheStrategy.ALL)
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(statusDotColor)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${item.label} · $status",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (item.failed) colors.error else downloadMutedTextColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            onClick = { onTogglePause(item.id) },
                            shape = CircleShape,
                            color = accentColor.copy(alpha = 0.14f),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = when {
                                        item.failed -> Icons.Rounded.Refresh
                                        item.isPaused -> Icons.Rounded.PlayArrow
                                        else -> Icons.Rounded.Pause
                                    },
                                    contentDescription = if (item.failed) "Retry" else if (item.isPaused) "Resume" else "Pause",
                                    tint = accentColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Surface(
                            onClick = { onCancel(item.id) },
                            shape = CircleShape,
                            color = colors.onBackground.copy(alpha = 0.08f),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Cancel Download",
                                    tint = colors.onBackground.copy(alpha = 0.72f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                if (item.active || fraction > 0f) {
                    Spacer(modifier = Modifier.height(10.dp))
                    if (item.active && fraction == 0f && !item.isPaused) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            strokeCap = StrokeCap.Round,
                            color = accentColor,
                            trackColor = colors.onBackground.copy(alpha = 0.12f)
                        )
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(6.dp)
                                    .clip(CircleShape),
                                strokeCap = StrokeCap.Round,
                                color = accentColor,
                                trackColor = colors.onBackground.copy(alpha = 0.12f)
                            )
                            Text(
                                text = "${(fraction.coerceIn(0f, 1f) * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = colors.onBackground.copy(alpha = 0.78f)
                            )
                        }
                    }
                }
            }
        }
    }
}
