package ani.saikou.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.saikou.R
import ani.saikou.media.Media
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import java.util.Locale

private val OngoingFill = Color(0xFF6BF170)

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun MediaPoster(
    media: Media,
    primary: Color,
    modifier: Modifier = Modifier,
    score: Int? = media.meanScore
) {
    Box(modifier) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(16.dp))

        ) {
            GlideImage(
                model = media.cover,
                contentDescription = media.userPreferredName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (score != null && score > 0) {
                Row(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .clip(RoundedCornerShape(topStart = 20.dp))
                        .background(primary.copy(alpha = 0.82f))
                        .padding(start = 8.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        String.format(Locale.US, "%.1f", score / 10f),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Icon(
                        painterResource(R.drawable.ic_round_star_24),
                        null,
                        Modifier.size(12.dp),
                        tint = Color.White
                    )
                }
            }
        }
        if (media.status == "RELEASING") {
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = (-3).dp, y = 3.dp)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(OngoingFill)

            )
        }
    }
}
