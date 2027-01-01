package ani.saikou.media.manga

import ani.saikou.media.details.MediaDetailsViewModel
import ani.saikou.media.sources.SourceAdapter
import ani.saikou.media.sources.SourceSearchDialogFragment
import ani.saikou.parsers.ShowResponse
import kotlinx.coroutines.CoroutineScope

class MangaSourceAdapter(
    sources: List<ShowResponse>,
    val model: MediaDetailsViewModel,
    val i: Int,
    val id: Int,
    fragment: SourceSearchDialogFragment,
    scope: CoroutineScope
) : SourceAdapter(sources, fragment, scope) {
    override suspend fun onItemClick(source: ShowResponse) {
        model.overrideMangaChapters(i, source, id)
    }
}