package ani.saikou.download.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.rounded.Check
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.shape.CircleShape
import ani.saikou.R
import ani.saikou.download.Download
import ani.saikou.download.OfflineMediaItem
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.bumptech.glide.signature.ObjectKey
import java.io.File

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun OfflineCard(
    item: OfflineMediaItem,
    onClick: (OfflineMediaItem) -> Unit,
    onSelect: () -> Unit,
    isSelected: Boolean,
    modifier: Modifier = Modifier
) {

    val colors = MaterialTheme.colorScheme
    val unit = if (item.manga) R.plurals.offline_chapter_unit else R.plurals.offline_episode_unit
    Column(modifier.width(108.dp)
        .semantics { selected = isSelected }
        .combinedClickable(onClick = { onClick(item) }, onLongClick = onSelect,
            onLongClickLabel = stringResource(R.string.library_select))
        .padding(top = 8.dp, bottom = 10.dp)) {
        Box(Modifier.fillMaxWidth().height(160.dp)) {
            GlideImage(
                model = if (item.coverVersion != null) File(item.coverPath) else item.coverPath,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).background(downloadCardColor)
            ) { request ->
                request.signature(ObjectKey(item.coverVersion ?: 0L)).error(R.drawable.ic_round_download_24)
            }
            if (isSelected) {
                Box(Modifier.matchParentSize().clip(RoundedCornerShape(16.dp))
                    .border(3.dp, colors.primary, RoundedCornerShape(16.dp)))
                Icon(Icons.Rounded.Check, null, Modifier.padding(8.dp).size(26.dp)
                    .background(colors.primary, CircleShape).padding(4.dp), tint = colors.onPrimary)
            }
            if (item.rating.isNotBlank()) {
                Row(
                    Modifier.align(Alignment.BottomEnd)
                        .background(colors.primary.copy(alpha = 0.75f), RoundedCornerShape(topStart = 20.dp, bottomEnd = 16.dp))
                        .padding(start = 10.dp, end = 6.dp, top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(item.rating, color = Color.White, fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelMedium)
                    Icon(painterResource(R.drawable.ic_round_star_24), null, Modifier.size(12.dp), tint = Color.White)
                }
            }
            if (item.isReleasing) {
                Box(Modifier.align(Alignment.BottomStart).size(16.dp)
                    .background(Color(0xFF6BF170), CircleShape).border(2.dp, Color(0xFF208358), CircleShape))
            }
        }
        Text(item.title, modifier = Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium,
            fontSize = 14.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row {
            Text(item.savedCount.toString(), color = colors.secondary, style = MaterialTheme.typography.bodyMedium)
            Text(" " + pluralStringResource(unit, item.savedCount), color = colors.onBackground.copy(alpha = 0.58f),
                style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        }
    }
}

@Composable
internal fun OfflineBookCard(
    book: Download,
    sizeText: String,
    onOpen: () -> Unit,
    onSelect: () -> Unit,
    selecting: Boolean,
    isSelected: Boolean,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) colors.primary.copy(alpha = 0.14f).compositeOver(downloadCardColor) else downloadCardColor,
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .semantics { selected = isSelected }
            .combinedClickable(onClick = onOpen, onLongClick = onSelect,
                onLongClickLabel = stringResource(R.string.library_select))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.secondary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoStories,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.number,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${book.title} · $sizeText",
                    style = MaterialTheme.typography.bodySmall,
                    color = downloadMutedTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (selecting) {
                Checkbox(checked = isSelected, onCheckedChange = null)
            } else IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = stringResource(R.string.delete),
                    tint = colors.onBackground.copy(alpha = 0.7f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
