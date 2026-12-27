package ani.saikou.download.ui.components

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import ani.saikou.R
import ani.saikou.databinding.ItemMediaCompactBinding
import ani.saikou.download.OfflineMediaItem
import com.bumptech.glide.Glide
import com.bumptech.glide.signature.ObjectKey
import java.io.File

@Composable
fun OfflineCard(
    item: OfflineMediaItem,
    onClick: (OfflineMediaItem) -> Unit,
    modifier: Modifier = Modifier
) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            val binding = ItemMediaCompactBinding.inflate(LayoutInflater.from(context))
            // The RecyclerView offsets this padding with negative margins. Compose supplies the gutters.
            (binding.itemCompactCard.parent as ViewGroup).updatePadding(left = 0, right = 0)
            (binding.itemCompactTitle.parent as ViewGroup).updateLayoutParams<ViewGroup.MarginLayoutParams> {
                marginStart = 0
                marginEnd = 0
            }
            binding.root.apply { tag = binding }
        },
        update = { view ->
            val binding = view.tag as ItemMediaCompactBinding
            with(binding) {
                root.setOnClickListener { onClick(item) }
                itemCompactTitle.text = item.title
                itemCompactOngoing.isVisible = item.isReleasing
                itemCompactScoreBG.isVisible = item.rating.isNotBlank()
                itemCompactScore.text = item.rating
                itemCompactUserProgress.text = item.savedCount.toString()
                val unit = if (item.manga) R.plurals.offline_chapter_unit else R.plurals.offline_episode_unit
                itemCompactTotal.text = " " + root.resources.getQuantityString(unit, item.savedCount)
                val local = File(item.coverPath).takeIf { it.isFile }
                Glide.with(itemCompactImage).load(local ?: item.coverPath)
                    .signature(ObjectKey(local?.lastModified() ?: 0L))
                    .error(R.drawable.ic_round_download_24)
                    .into(itemCompactImage)
            }
        }
    )
}
