package ani.saikou.home.browse

import ani.saikou.connections.anilist.SearchResults
import ani.saikou.media.components.MediaAdaptor

/** A refresh replaces page one. Replayed and overlapping pages must not duplicate cards. */
internal fun SearchResults.mergePopular(incoming: SearchResults, adapter: MediaAdaptor) {
    if (incoming.page == 1) {
        if (results.size == incoming.results.size &&
            results.indices.all { results[it] === incoming.results[it] }) return
        val fresh = incoming.results.distinctBy { it.id }
        val previous = results.size
        results.clear()
        results.addAll(fresh)
        // A full ConcatAdapter invalidation detaches the animated header above Popular.
        val shared = minOf(previous, fresh.size)
        if (shared > 0) adapter.notifyItemRangeChanged(0, shared)
        if (previous > shared) adapter.notifyItemRangeRemoved(shared, previous - shared)
        if (fresh.size > shared) adapter.notifyItemRangeInserted(shared, fresh.size - shared)
        return
    }
    if (incoming.page <= page) return
    val ids = results.mapTo(HashSet()) { it.id }
    val start = results.size
    incoming.results.filterTo(results) { ids.add(it.id) }
    if (results.size > start) adapter.notifyItemRangeInserted(start, results.size - start)
}
