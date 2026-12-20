package ani.saikou.download.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.saikou.download.OfflineMediaItem
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.signature.ObjectKey
import java.io.File

private val PosterWidth = 108.dp
private val PosterHeight = 160.dp
private val CardCornerRadius = 16.dp
private val ReleasingGreen = Color(0xFF4ADE80)

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun OfflineCard(
    item: OfflineMediaItem,
    onClick: (OfflineMediaItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val modelAndSignature = remember(item.coverPath) {
        val file = File(item.coverPath)
        val model: Any = if (file.exists()) file else item.coverPath
        val signature = if (file.exists()) {
            ObjectKey("${file.absolutePath}_${file.lastModified()}")
        } else {
            ObjectKey(item.coverPath)
        }
        model to signature
    }

    val badgeColor = (item.ratingColor ?: MaterialTheme.colorScheme.primary).copy(alpha = 0.88f)

    Column(
        modifier = modifier
            .width(PosterWidth)
            .clickable { onClick(item) }
            .padding(bottom = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .width(PosterWidth)
                .height(PosterHeight + 8.dp)
        ) {
            Surface(
                modifier = Modifier
                    .width(PosterWidth)
                    .height(PosterHeight)
                    .align(Alignment.TopCenter),
                shape = RoundedCornerShape(CardCornerRadius),
                shadowElevation = 4.dp,
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    GlideImage(
                        model = modelAndSignature.first,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    ) { requestBuilder ->
                        requestBuilder
                            .signature(modelAndSignature.second)
                            .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)
                    }

                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .clip(
                                RoundedCornerShape(
                                    topStart = 12.dp,
                                    topEnd = 0.dp,
                                    bottomStart = 0.dp,
                                    bottomEnd = CardCornerRadius
                                )
                            )
                            .background(badgeColor)
                            .padding(start = 8.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = item.rating,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            ),
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false
                        )
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }

            if (item.isReleasing) {
                Surface(
                    modifier = Modifier
                        .size(16.dp)
                        .align(Alignment.BottomStart),
                    shape = CircleShape,
                    shadowElevation = 4.dp,
                    color = ReleasingGreen
                ) {}
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 14.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium
            ),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(PosterWidth)
        )

        Spacer(modifier = Modifier.height(2.dp))

        Text(
            text = item.progressText,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 12.sp,
                lineHeight = 16.sp
            ),
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.58f),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(PosterWidth)
        )
    }
}