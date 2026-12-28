package ani.saikou.others

import ani.saikou.BuildConfig
import ani.saikou.FileUrl
import ani.saikou.client
import ani.saikou.currContext
import ani.saikou.media.Media
import ani.saikou.media.anime.Episode
import ani.saikou.media.anime.mpv.PlayerRepository
import ani.saikou.tryWithSuspend
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.String

object TheMovieDatabase {

    private val prefetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val hostUrl:  String = BuildConfig.SERVER_URL
    val apiKey: String = BuildConfig.MY_CUSTOM_API_KEY

    private val authHeaders get() = mapOf("x-api-key" to apiKey)

    private suspend fun fetchMetadata(mediaId: Int): TmdbMetaResponse? =
        tryWithSuspend {
            val url = "$hostUrl/api/anilist/anime/$mediaId/meta"
            client.get(url, timeout = 20L, headers = authHeaders)
                .parsed<TmdbMetaResponse>()
        }

    suspend fun getTmdbEpisodesDetails(media: Media): Map<String, Episode>? {
        val result = fetchMetadata(media.id) ?: return null
        val data = result.data ?: return null

        media.idTMDB = data.tmdbId.toString()

        val bestLogo = data.artWorks?.logos?.firstOrNull()
        val bestBackdrop = data.backdrop ?: data.artWorks?.backdrop?.firstOrNull()

        media.anime?.tmdbLogo = bestLogo
        media.anime?.tmdbBackdrop = bestBackdrop

        preloadArtwork(bestLogo, bestBackdrop)

        return data.episodeDetails()
    }

    suspend fun getEpisodeDetails(mediaId: Int): Map<String, Episode>? =
        fetchMetadata(mediaId)?.data?.episodeDetails()

    private fun TmdbData.episodeDetails(): Map<String, Episode>? {
        val episodes = parsedEpisodes ?: return null

        return episodes.mapNotNull { ep ->
            val key = ep.episodeNumber?.toString() ?: return@mapNotNull null

            key to Episode(
                number = key,
                title = ep.title,
                desc = ep.summary,
                seasonNumber = ep.seasonNumber,
                seasonEpisodeNumber = ep.seasonEpisodeNumber,
                thumb = FileUrl[ep.images],
            )
        }.toMap()
    }

    private fun preloadArtwork(vararg urls: String?) {
        val context = currContext()?.applicationContext ?: return

        urls.filterNotNull().forEach { url ->
            prefetchScope.launch {
                try {
                    Glide.with(context)
                        .load(url)
                        .diskCacheStrategy(DiskCacheStrategy.ALL)
                        .skipMemoryCache(false)
                        .preload()
                } catch (_: Exception) {
                }
            }
        }
    }

    suspend fun fetchSkipTimes(
        tmdbId: Int,
        season: Int?,
        episode: Int?,
        durationMs: Long?
    ): List<PlayerRepository.SkipInterval>? {
        val url = buildString {
            append("https://api.theintrodb.org/v4/media?tmdb_id=$tmdbId")
            if (season != null && episode != null) {
                append("&season=$season&episode=$episode")
            }
            if (durationMs != null) {
                append("&duration_ms=$durationMs")
            }
        }

        return tryWithSuspend {
            val data = client.get(url).parsed<SkipTimeResponse>()
            mapSkipTimesToUnified(data)
        }
    }

    private fun mapSkipTimesToUnified(res: SkipTimeResponse): List<PlayerRepository.SkipInterval> =
        buildList {
            fun addSegments(type: String, segments: List<RawSkipSegment>) {
                segments.forEach { segment ->
                    val startMs = segment.startMs ?: 0L
                    val endMs = segment.endMs

                    add(
                        PlayerRepository.SkipInterval(
                            startTimeMs = startMs,
                            endTimeMs = endMs,
                            type = type,
                            durationMs = endMs?.let { it - startMs },
                            startsAtBeginning = startMs == 0L,
                            endsAtMediaEnd = endMs == null
                        )
                    )
                }
            }

            addSegments("Opening", res.intro)
            addSegments("Recap", res.recap)
            addSegments("Ending", res.credits)
            addSegments("Preview", res.preview)
        }

    suspend fun getAudioInfo(media: Media): AniScheduleEpisodeInfo? =
        tryWithSuspend {
            val url = "$hostUrl/api/anilist/anime/${media.id}/anischedule"
            client.get(url, timeout = 20L, headers = authHeaders)
                .parsed<AniScheduleResponse>()
                .data
                ?.episodeInfo
        }

    private fun isAired(audio: AniScheduleAudio?, number: String): Boolean {
        val total = audio?.total ?: return false
        if (total <= 0) return false
        val num = number.toFloatOrNull() ?: return false
        return num <= total
    }

    fun applyAudioInfo(ep: Episode, info: AniScheduleEpisodeInfo?) {
        if (ep.audioFromSource) return

        val sub = info?.sub
        ep.isSub = if (sub?.total != null) isAired(sub, ep.number) else true
        ep.isDub = isAired(info?.dub, ep.number)
    }

    @Serializable
    data class AniScheduleResponse(
        val data: AniScheduleData? = null
    )

    @Serializable
    data class AniScheduleData(
        val episodeInfo: AniScheduleEpisodeInfo? = null
    )

    @Serializable
    data class AniScheduleEpisodeInfo(
        val sub: AniScheduleAudio? = null,
        val dub: AniScheduleAudio? = null
    )

    @Serializable
    data class AniScheduleAudio(
        val total: Int? = null,
        val nextRelease: String? = null
    )

    @Serializable
    data class SkipTimeResponse(
        val type: String,
        val season: Int? = null,
        val episode: Int? = null,
        val intro: List<RawSkipSegment> = emptyList(),
        val recap: List<RawSkipSegment> = emptyList(),
        val credits: List<RawSkipSegment> = emptyList(),
        val preview: List<RawSkipSegment> = emptyList()
    )

    @Serializable
    data class RawSkipSegment(
        @SerialName("start_ms") val startMs: Long?,
        @SerialName("end_ms") val endMs: Long?
    )

    @Serializable
    data class TmdbMetaResponse(
        val data: TmdbData? = null
    )

    @Serializable
    data class TmdbData(
        val tmdbId: Int? = null,
        val name: String? = null,
        val originalName: String? = null,
        val backdrop: String? = null,
        val posterImage: String? = null,
        val artWorks: TmdbArtWorks? = null,
        val parsedEpisodes: List<Episodes>? = emptyList()
    )

    @Serializable
    data class TmdbArtWorks(
        val backdrop: List<String>? = emptyList(),
        val logos: List<String>? = emptyList(),
        val posterImages: List<String>? = emptyList()
    )

    @Serializable
    data class Episodes(
        val airDate: String? = null,
        val seasonEpisodeNumber: Int? = null,
        val tmdbId: Int? = null,
        val title: String? = null,
        val summary: String? = null,
        val seasonNumber: Int? = null,
        val images: String? = null,
        val episodeNumber: Int? = null
    )
}