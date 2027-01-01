package ani.saikou.compose

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.saikou.R
import ani.saikou.media.Media
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage

@OptIn(ExperimentalGlideComposeApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun LargeMediaCard(
    media: Media,
    navBg: Color,
    primary: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(navBg)
            .combinedClickable(role = Role.Button, onClick = onClick, onLongClick = onLongClick)
    ) {
        if (!media.banner.isNullOrBlank()) {
            GlideImage(
                model = media.banner,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(152.dp)
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(154.dp)
                    .background(
                        Brush.verticalGradient(
                            0f to navBg.copy(alpha = 0.10f),
                            0.52f to navBg.copy(alpha = 0.82f),
                            0.70f to navBg.copy(alpha = 0.97f),
                            0.78f to navBg,
                            1f to navBg
                        )
                    )
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            MediaPoster(
                media = media,
                primary = primary,
                modifier = Modifier
                    .width(108.dp)
                    .height(160.dp)
            )
            Column(
                Modifier
                    .weight(1f)
                    .padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    media.userPreferredName,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 20.sp),
                    fontWeight = FontWeight.Bold,
                    color = colors.onBackground,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                TotalUnitText(media)
            }
        }
    }
}

@Composable
private fun TotalUnitText(media: Media) {
    val colors = MaterialTheme.colorScheme
    val total = mediaTotalText(media)
    val unit = if (media.anime != null) stringResource(R.string.eps) else stringResource(R.string.chaps)
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = colors.onBackground, fontWeight = FontWeight.SemiBold)) {
                append("$total ")
            }
            withStyle(
                SpanStyle(
                    color = colors.onBackground.copy(alpha = 0.66f),
                    fontWeight = FontWeight.Medium
                )
            ) {
                append(unit)
            }
        },
        style = MaterialTheme.typography.bodyMedium,
        maxLines = 1
    )
}

internal fun mediaTotalText(media: Media): String {
    val total = media.anime?.totalEpisodes ?: media.manga?.totalChapters
    return if (total != null && total > 0) total.toString() else "??"
}
