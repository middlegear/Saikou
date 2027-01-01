package ani.saikou.home.browse

import ani.saikou.connections.anilist.SearchResults
import ani.saikou.media.components.MediaAdaptor

/** A refresh replaces page one. Replayed and overlapping pages must not duplicate cards. */
internal fun SearchResults.mergePopular(incoming: SearchResults, adapter: MediaAdaptor) {
    if (incoming.page == 1) {
        if (results.size == incoming.results.size &&
            results.indices.all { results[it] === incoming.results[it] }) return
        val fresh = incoming.results.distinctBy { it.id }
        results.clear()
        results.addAll(fresh)
        adapter.notifyDataSetChanged()
        return
    }
    if (incoming.page <= page) return
    val ids = results.mapTo(HashSet()) { it.id }
    val start = results.size
    incoming.results.filterTo(results) { ids.add(it.id) }
    if (results.size > start) adapter.notifyItemRangeInserted(start, results.size - start)
}
