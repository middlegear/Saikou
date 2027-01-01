package ani.saikou.media.details

import android.app.Activity
import android.os.Handler
import android.os.Looper
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.saikou.FileUrl
import ani.saikou.R
import ani.saikou.connections.anilist.Anilist
import ani.saikou.currContext
import ani.saikou.download.offline
import ani.saikou.loadData
import ani.saikou.logger
import ani.saikou.media.Media
import ani.saikou.media.Selected
import ani.saikou.media.anime.Episode
import ani.saikou.media.anime.SelectorDialogFragment
import ani.saikou.media.manga.MangaChapter
import ani.saikou.others.Jikan
import ani.saikou.others.TheMovieDatabase
import ani.saikou.parsers.Book
import ani.saikou.parsers.MangaImage
import ani.saikou.parsers.MangaReadSources
import ani.saikou.parsers.NovelSources
import ani.saikou.parsers.ShowResponse
import ani.saikou.parsers.VideoExtractor
import ani.saikou.parsers.WatchSources
import ani.saikou.saveData
import ani.saikou.snackString
import ani.saikou.tryWithSuspend
import com.bumptech.glide.load.resource.bitmap.BitmapTransformation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

class MediaDetailsViewModel : ViewModel() {
    val scrolledToTop = MutableLiveData(true)

    fun saveSelected(id: Int, data: Selected, activity: Activity? = null) {
        saveData("$id-select", data, activity)
    }

    fun loadSelected(media: Media): Selected {
        return loadData<Selected>("${media.id}-select") ?: Selected().let {
            val available = when {
                media.format == "NOVEL" -> novelSources
                media.anime != null && media.isAdult -> ani.saikou.parsers.HAnimeSources
                media.anime != null -> ani.saikou.parsers.AnimeSources
                media.isAdult -> ani.saikou.parsers.HMangaSources
                else -> ani.saikou.parsers.MangaSources
            }.list
            val key = if (media.anime != null) "settings_def_anime_source" else "settings_def_manga_source"
            val preferred = if (media.isAdult) null else loadData<Int>(key)
            it.source = when {
                media.format == "NOVEL" -> 0
                preferred == ani.saikou.parsers.BaseSources.NONE -> preferred
                else -> available.firstOrNull { source -> source.sourceId == preferred }?.sourceId
                    ?: available.firstOrNull()?.sourceId ?: ani.saikou.parsers.BaseSources.NONE
            }
            it.preferDub = loadData("settings_prefer_dub") ?: false
            if (it.source != ani.saikou.parsers.BaseSources.NONE) saveSelected(media.id, it)
            it
        }
    }

    var continueMedia: Boolean? = null
    private var loading = false

    private val media: MutableLiveData<Media> = MutableLiveData<Media>(null)
    fun getMedia(): LiveData<Media> = media

    fun loadMedia(m: Media, fromDownloads: Boolean = false) {
        if (!loading) {
            loading = true
            viewModelScope.launch(Dispatchers.IO) {
                val mediaDetails = Anilist.query.mediaDetails(m)
                media.postValue(mediaDetails)

                val status = mediaDetails.status
                val hasAired = status == "RELEASING" || status == "FINISHED" || status == "HIATUS"
                // Saved episodes can reopen without an AniList airing status.
                if (mediaDetails.anime != null && (hasAired || (fromDownloads && status == null))) {
                    launch {
                        try {
                            loadTmdbEpisodes(mediaDetails)
                        } catch (e: Exception) {
                            logger("Failed to load TMDB episodes: ${e.message}", true)
                        }
                    }

                    launch {
                        try {
                            loadFillerEpisodes(mediaDetails)
                        } catch (e: Exception) {
                            logger("Failed to load filler episodes: ${e.message}", true)
                        }
                    }

                    launch {
                        try {
                            loadAudioInfo(mediaDetails)
                        } catch (e: Exception) {
                            logger("Failed to load audio info: ${e.message}", true)
                        }
                    }
                }

                loading = false
            }
        }
    }

    fun setMedia(m: Media) {
        media.postValue(m)
        if (m.offline) return
        if (m.anime != null) {
            viewModelScope.launch(Dispatchers.IO) {
                launch { loadTmdbEpisodes(m) }
                launch { loadFillerEpisodes(m) }
                launch {
                    try {
                        loadAudioInfo(m)
                    } catch (e: Exception) {
                        logger("Failed to load audio info: ${e.message}", true)
                    }
                }
            }
        }
    }

    val responses = MutableLiveData<List<ShowResponse>?>(null)

    private var tmdbEpisodesMediaId: Int? = null
    private val tmdbEpisodes: MutableLiveData<Map<String, Episode>> =
        MutableLiveData<Map<String, Episode>>(null)

    fun getTmdbEpisodes(): LiveData<Map<String, Episode>> = tmdbEpisodes

    suspend fun loadTmdbEpisodes(s: Media) {
        tryWithSuspend {
            val needsLoad = tmdbEpisodesMediaId != s.id || tmdbEpisodes.value.isNullOrEmpty()

            if (needsLoad) {
                val result = TheMovieDatabase.getTmdbEpisodesDetails(s)
                if (result != null && result.isNotEmpty()) {
                    tmdbEpisodesMediaId = s.id
                    tmdbEpisodes.postValue(result)
                    if (epsLoaded.isNotEmpty()) {
                        epsLoaded.values.forEach { applyMetadataToEpisodes(it, s) }
                        episodes.postValue(epsLoaded)
                    }
                }
            }
        }
    }

    private var fillerEpisodesMediaId: Int? = null
    private val fillerEpisodes: MutableLiveData<Map<String, Episode>> =
        MutableLiveData<Map<String, Episode>>(null)

    fun getFillerEpisodes(): LiveData<Map<String, Episode>> = fillerEpisodes

    suspend fun loadFillerEpisodes(s: Media) {
        tryWithSuspend {
            val malId = s.idMAL ?: return@tryWithSuspend
            val needsLoad = fillerEpisodesMediaId != malId || fillerEpisodes.value == null

            if (needsLoad) {
                val result = Jikan.getEpisodes(malId)
                if (result.isNotEmpty()) {
                    fillerEpisodesMediaId = malId
                    fillerEpisodes.postValue(result)
                    if (epsLoaded.isNotEmpty()) {
                        epsLoaded.values.forEach { applyMetadataToEpisodes(it, s) }
                        episodes.postValue(epsLoaded)
                    }
                }
            }
        }
    }

    private var audioInfoMediaId: Int? = null
    private var audioInfo: TheMovieDatabase.AniScheduleEpisodeInfo? = null

    fun currentAudioInfo(): TheMovieDatabase.AniScheduleEpisodeInfo? = audioInfo

    suspend fun loadAudioInfo(s: Media) {
        tryWithSuspend {
            if (audioInfoMediaId == s.id) return@tryWithSuspend
            val result = TheMovieDatabase.getAudioInfo(s) ?: return@tryWithSuspend // don't cache failures
            audioInfo = result
            audioInfoMediaId = s.id
            if (epsLoaded.isNotEmpty()) {
                epsLoaded.values.forEach { applyMetadataToEpisodes(it, s) }
                episodes.postValue(epsLoaded)
            }
        }
    }

    private fun applyMetadataToEpisodes(
        episodes: MutableMap<String, Episode>,
        media: Media
    ) {
        val tmdb = tmdbEpisodes.value
        val filler = fillerEpisodes.value

        episodes.forEach { (num, ep) ->
            TheMovieDatabase.applyAudioInfo(ep, audioInfo)

            filler?.get(num)?.let { f ->
                ep.title = ep.title ?: f.title
                ep.filler = f.filler
            }
            tmdb?.get(num)?.let { t ->
                if (!t.title.isNullOrBlank()) ep.title = t.title
                if (!t.desc.isNullOrBlank()) ep.desc = t.desc
                if (t.thumb != null) {
                    ep.thumb = t.thumb
                } else if (ep.thumb == null) {
                    ep.thumb = FileUrl[media.cover]
                }
                ep.seasonNumber = t.seasonNumber ?: ep.seasonNumber
                ep.seasonEpisodeNumber = t.seasonEpisodeNumber
            }
        }
    }

    var watchSources: WatchSources? = null

    private val episodes = MutableLiveData<MutableMap<Int, MutableMap<String, Episode>>>(null)
    private val epsLoaded = mutableMapOf<Int, MutableMap<String, Episode>>()
    fun getEpisodes(): LiveData<MutableMap<Int, MutableMap<String, Episode>>> = episodes

    suspend fun loadEpisodes(media: Media, i: Int) {
        if (!epsLoaded.containsKey(i)) {
            val result = watchSources?.loadEpisodesFromMedia(i, media) ?: return
            epsLoaded[i] = result
        }
        applyMetadataToEpisodes(epsLoaded[i]!!, media)
        episodes.postValue(epsLoaded)
    }

    suspend fun forceLoadEpisode(media: Media, i: Int) {
        val result = watchSources?.loadEpisodesFromMedia(i, media) ?: return
        epsLoaded[i] = result
        applyMetadataToEpisodes(epsLoaded[i]!!, media)
        episodes.postValue(epsLoaded)
    }

    suspend fun overrideEpisodes(i: Int, source: ShowResponse, id: Int) {
        watchSources?.saveResponse(i, id, source)
        val result = watchSources?.loadEpisodes(i, source.link, source.extra) ?: return
        epsLoaded[i] = result
        media.value?.let { applyMetadataToEpisodes(epsLoaded[i]!!, it) }
        episodes.postValue(epsLoaded)
    }

    private var episode = MutableLiveData<Episode?>(null)
    fun getEpisode(): LiveData<Episode?> = episode

    // Loading candidates must not notify the player before the selector chooses a release.
    suspend fun loadEpisodeVideos(ep: Episode, i: Int, onServer: (VideoExtractor) -> Unit = {}) {
        val link = ep.link ?: return
        if (ep.allStreams && !ep.extractors.isNullOrEmpty()) {
            ep.extractors?.forEach(onServer)
            return
        }
        val list = java.util.Collections.synchronizedList(mutableListOf<VideoExtractor>())
        ep.extractors = list
        watchSources?.get(i)?.loadByVideoServers(link, ep.extra) { extractor ->
            if (extractor.videos.isNotEmpty()) {
                list.add(extractor)
                onServer(extractor)
            }
        }
        currentCoroutineContext().ensureActive()
        if (ep.extractors !== list) return
        ep.allStreams = list.isNotEmpty()
    }

    fun setEpisode(ep: Episode?, who: String) {
        logger("set episode ${ep?.number} - $who", false)
        episode.postValue(ep)
        MainScope().launch(Dispatchers.Main) {
            episode.value = null
        }
    }

    val epChanged = MutableLiveData(true)
    fun onEpisodeClick(
        media: Media,
        i: String,
        manager: FragmentManager,
        launch: Boolean = true,
        prevEp: String? = null,
        chooseServer: Boolean = false
    ) {
        Handler(Looper.getMainLooper()).post {
            if (manager.findFragmentByTag("dialog") == null && !manager.isDestroyed) {
                if (media.anime?.episodes?.get(i) != null) {
                    media.anime.selectedEpisode = i
                } else {
                    snackString(currContext()?.getString(R.string.episode_not_found, i))
                    return@post
                }
                media.selected = this.loadSelected(media)
                val selector =
                    SelectorDialogFragment.newInstance(if (chooseServer) null else media.selected!!.server, launch, prevEp)
                selector.show(manager, "dialog")
            }
        }
    }

    var mangaReadSources: MangaReadSources? = null

    private val mangaChapters =
        MutableLiveData<MutableMap<Int, MutableMap<String, MangaChapter>>>(null)
    private val mangaLoaded = mutableMapOf<Int, MutableMap<String, MangaChapter>>()
    fun getMangaChapters(): LiveData<MutableMap<Int, MutableMap<String, MangaChapter>>> =
        mangaChapters

    suspend fun loadMangaChapters(media: Media, i: Int) {
        logger("Loading Manga Chapters : $mangaLoaded")
        if (!mangaLoaded.containsKey(i)) tryWithSuspend {
            mangaLoaded[i] =
                mangaReadSources?.loadChaptersFromMedia(i, media) ?: return@tryWithSuspend
        }
        mangaChapters.postValue(mangaLoaded)
    }

    suspend fun overrideMangaChapters(i: Int, source: ShowResponse, id: Int) {
        mangaReadSources?.saveResponse(i, id, source)
        tryWithSuspend {
            mangaLoaded[i] = mangaReadSources?.loadChapters(i, source) ?: return@tryWithSuspend
        }
        mangaChapters.postValue(mangaLoaded)
    }

    private val mangaChapter = MutableLiveData<MangaChapter?>(null)
    fun getMangaChapter(): LiveData<MangaChapter?> = mangaChapter
    suspend fun loadMangaChapterImages(
        chapter: MangaChapter,
        media: Media,
        context: android.content.Context,
        post: Boolean = true
    ): Boolean {
        return tryWithSuspend(true) {
            val local = ani.saikou.download.savedPages(context, media.id, chapter)
            val images = when {
                local.isNotEmpty() -> local
                chapter.link.startsWith(ani.saikou.download.OFFLINE_CHAPTER) -> return@tryWithSuspend false
                else -> mangaReadSources?.get(media.selected!!.source)?.loadImages(chapter.link)
                    ?: return@tryWithSuspend false
            }
            // A prefetched chapter may have switched between online and local pages.
            val loaded = if (chapter.images().isNotEmpty() && chapter.images() != images) chapter.copy() else chapter
            loaded.addImages(images)
            if (post) mangaChapter.postValue(loaded)
            true
        } ?: false
    }

    fun loadTransformation(mangaImage: MangaImage, source: Int): BitmapTransformation? {
        return if (mangaImage.useTransformation) mangaReadSources?.get(source)
            ?.getTransformation() else null
    }

    val novelSources = NovelSources
    val novelResponses = MutableLiveData<List<ShowResponse>>(null)

    suspend fun searchNovels(query: String, i: Int) {
        val source = novelSources[i]
        tryWithSuspend(post = true) {
            novelResponses.postValue(source.search(query))
        }
    }

    suspend fun autoSearchNovels(media: Media) {
        val source = novelSources[media.selected?.source ?: 0]
        tryWithSuspend(post = true) {
            novelResponses.postValue(source.sortedSearch(media))
        }
    }

    val book: MutableLiveData<Book> = MutableLiveData(null)
    suspend fun loadBook(novel: ShowResponse, i: Int) {
        tryWithSuspend {
            book.postValue(novelSources[i].loadBook(novel.link, novel.extra))
        }
    }
}
