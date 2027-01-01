package ani.saikou.parsers

import ani.saikou.Lazier
import ani.saikou.media.anime.Episode
import ani.saikou.media.manga.MangaChapter
import ani.saikou.media.Media
import ani.saikou.tryWithSuspend
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive


abstract class WatchSources : BaseSources() {

    override operator fun get(i: Int): AnimeParser =
        (list.firstOrNull { it.sourceId == i } ?: list.first()).get.value as AnimeParser

    suspend fun loadEpisodesFromMedia(i: Int, media: Media): MutableMap<String, Episode> {

        if (!hasSource(i)) return mutableMapOf()
        currentCoroutineContext().ensureActive()

        val res = tryWithSuspend(post = false, snackbar = false) { get(i).autoSearch(media) }
            ?: return mutableMapOf()

        val preloaded = res.episodes
        if (!preloaded.isNullOrEmpty()) {
            return preloaded.associateBy({ it.number }) {
                Episode(
                    number = it.number,
                    link = it.link,
                    title = it.title,
                    desc = it.description,
                    thumb = it.thumbnail,
                    isSub = it.isSub,
                    isDub = it.isDub,
                    audioFromSource = it.isSub || it.isDub,
                    extra = it.extra
                )
            }.toMutableMap()
        }

        val link = res.link
        if (link.isBlank()) {
            return mutableMapOf()
        }

        currentCoroutineContext().ensureActive()

        return loadEpisodes(i, link, res.extra)
    }

    suspend fun loadEpisodes(
        i: Int,
        showLink: String,
        extra: Map<String, String>?
    ): MutableMap<String, Episode> {

        return tryWithSuspend(
            post = false, snackbar = false
        ) {
            if (showLink.isBlank()) return@tryWithSuspend mutableMapOf()
            currentCoroutineContext().ensureActive()
            get(i).loadEpisodes(showLink, extra).associateBy({ it.number }) {
                Episode(
                    number = it.number,
                    link = it.link,
                    title = it.title,
                    desc = it.description,
                    thumb = it.thumbnail,
                    isSub = it.isSub,
                    isDub = it.isDub,
                    audioFromSource = it.isSub || it.isDub,
                    extra = it.extra
                )
            }.toMutableMap()
        } ?: mutableMapOf()
    }
}

abstract class MangaReadSources : BaseSources() {

    override operator fun get(i: Int): MangaParser {
        return (list.firstOrNull { it.sourceId == i } ?: list.first()).get.value as MangaParser
    }

    suspend fun loadChaptersFromMedia(i: Int, media: Media): MutableMap<String, MangaChapter> {
        if (!hasSource(i)) return mutableMapOf()
        return tryWithSuspend(true) {
            val res = get(i).autoSearch(media) ?: return@tryWithSuspend mutableMapOf()
            loadChapters(i, res)
        } ?: mutableMapOf()
    }

    suspend fun loadChapters(i: Int, show: ShowResponse): MutableMap<String, MangaChapter> {
        val map = mutableMapOf<String, MangaChapter>()
        val parser = get(i)
        tryWithSuspend(true) {
            parser.loadChapters(show.link, show.extra).forEach {
                map[it.number] = MangaChapter(it)
            }
        }
        return map
    }
}

abstract class NovelReadSources : BaseSources() {
    override operator fun get(i: Int): NovelParser {
        return (list.getOrNull(i) ?: list[0]).get.value as NovelParser
    }
}

abstract class BaseSources {
    companion object {
        const val NONE = -1
    }

    fun hasSource(id: Int) = list.any { it.sourceId == id }
    abstract val list: List<Lazier<BaseParser>>

    val names: List<String> get() = list.map { it.name }

    fun nameFor(id: Int): String = list.firstOrNull { it.sourceId == id }?.name
        ?: ani.saikou.currContext()?.getString(ani.saikou.R.string.none) ?: "None"

    fun flushText() {
        list.forEach {
            if (it.get.isInitialized())
                it.get.value.showUserText = ""
        }
    }

    open operator fun get(i: Int): BaseParser {
        return list[i].get.value
    }

    fun saveResponse(i: Int, mediaId: Int, response: ShowResponse) {
        get(i).saveShowResponse(mediaId, response, true)
    }
}
