package ani.saikou.compose

import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import ani.saikou.R
import ani.saikou.media.Media
import ani.saikou.media.details.MediaDetailsActivity
import ani.saikou.media.editor.MediaListDialogSmallFragment

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FragmentActivity.MediaGridCard(media: Media, modifier: Modifier = Modifier) {
    CompactMediaCard(
        media, modifier,
        onClick = { startActivity(Intent(this, MediaDetailsActivity::class.java).putExtra("media", media)) },
        onLongClick = {
            if (supportFragmentManager.findFragmentByTag("list") == null)
                MediaListDialogSmallFragment.newInstance(media).show(supportFragmentManager, "list")
        }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CompactMediaCard(
    media: Media,
    modifier: Modifier = Modifier,
    searchResult: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val primary = colors.primary
    val secondary = colors.secondary
    Column(
        modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val personal = media.userScore.takeIf { !searchResult && it > 0 }
        MediaPoster(
            media,
            if (personal != null) secondary else primary,
            Modifier
                .fillMaxWidth()
                .aspectRatio(108f / (if (searchResult) 156f else 160f)),
            personal ?: media.meanScore
        )
        if (!searchResult) media.relation?.let { relation ->
            Row(
                Modifier
                    .padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    painterResource(
                        if (media.anime != null) R.drawable.ic_round_movie_filter_24
                        else R.drawable.ic_round_import_contacts_24
                    ),
                    null,
                    Modifier.size(13.dp),
                    tint = secondary
                )
                Text(
                    relation.uppercase(),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = secondary
                )
            }
        }
        Text(
            media.userPreferredName,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 13.5.sp,
                lineHeight = 18.sp
            ),
            fontWeight = FontWeight.SemiBold,
            color = colors.onBackground,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = secondary, fontWeight = FontWeight.Bold)) {
                    if (!searchResult || (media.userProgress ?: 0) > 0) append(media.userProgress?.toString() ?: "~")
                }
                withStyle(
                    SpanStyle(
                        color = colors.onBackground.copy(alpha = 0.58f),
                        fontWeight = FontWeight.SemiBold
                    )
                ) {
                    if (searchResult) {
                        if ((media.userProgress ?: 0) > 0) append(" ")
                        append("/ " + mediaTotalText(media))
                    } else {
                        media.anime?.nextAiringEpisode?.let { append(" / $it") }
                        append(" / " + (media.anime?.totalEpisodes ?: media.manga?.totalChapters ?: "~"))
                    }
                }
            },
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
