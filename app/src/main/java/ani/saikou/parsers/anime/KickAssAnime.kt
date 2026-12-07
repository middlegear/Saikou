package ani.saikou.parsers.anime

import ani.saikou.FileUrl
import ani.saikou.client
import ani.saikou.parsers.AnimeParser
import ani.saikou.parsers.Episode
import ani.saikou.parsers.ShowResponse
import ani.saikou.parsers.VideoExtractor
import ani.saikou.parsers.VideoServer
import ani.saikou.parsers.anime.extractors.KickAssAnimeExtractor
import ani.saikou.tryWithSuspend
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.InternalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder

@OptIn(InternalSerializationApi::class)
class KickAssAnime : AnimeParser() {

    override val name = "KickAssAnime"
    override val saveName = "KickAssAnime"
    override val hostUrl = "https://kaa.lt"
    override val isDubAvailableSeparately = false

    private val apiUrl: String
        get() = "$hostUrl/api/show"

    override suspend fun search(query: String): List<ShowResponse> =
        tryWithSuspend(post = false, snackbar = true) {
            if (query.isBlank()) return@tryWithSuspend emptyList()

            val body = buildJsonObject {
                put("page", 1)
                put("query", query)
            }.toString().toRequestBody("application/json".toMediaType())

            val res = client.post(
                "$hostUrl/api/fsearch",
                headers = mapOf(
                    "Accept" to "application/json, text/plain, */*",
                    "Referer" to "$hostUrl/search?q=${URLEncoder.encode(query, "utf-8")}"
                ),
                requestBody = body
            ).parsed<SearchResponse>()

            res.result.map { item ->
                ShowResponse(
                    name = item.title.ifBlank { item.title_en.orEmpty() },
                    link = item.slug,
                    coverUrl = FileUrl("$hostUrl/${item.poster.url.trimStart('/')}")
                )
            }
        } ?: emptyList()

    /** Single episodes request. [page] = null omits the page param (used for the dub lookup). */
    private suspend fun fetchEpisodesPage(
        animeLink: String,
        lang: String,
        page: Int? = null
    ): EpisodesResponse? = runCatching {
        val params = buildMap {
            put("lang", lang)
            if (page != null) put("page", page.toString())
        }
        client.get("$apiUrl/$animeLink/episodes", params = params).parsed<EpisodesResponse>()
    }.getOrNull()

    /** Page 1, then only the pages the server actually reports, in parallel. */
    private suspend fun fetchAllPagesForLang(animeLink: String, lang: String): List<EpisodeItem> {
        val firstPage = fetchEpisodesPage(animeLink, lang, 1) ?: return emptyList()

        val extraPages = firstPage.pages
            .mapNotNull { it.number }
            .filter { it != 1 }
            .distinct()

        val others = if (extraPages.isNotEmpty()) {
            coroutineScope {
                extraPages.map { pageNum ->
                    async { fetchEpisodesPage(animeLink, lang, pageNum)?.result.orEmpty() }
                }.awaitAll().flatten()
            }
        } else emptyList()

        return firstPage.result + others
    }

    /**
     * One request: the response's page metadata lists every dubbed episode number,
     * so there's no need to download each dub page.
     */
    private suspend fun fetchDubbedNumbers(animeLink: String): Set<Double> {
        val res = fetchEpisodesPage(animeLink, SECONDARY_LANG) ?: return emptySet()
        val nums = HashSet<Double>()
        res.pages.forEach { page ->
            page.eps.forEach { el -> (el as? JsonPrimitive)?.doubleOrNull?.let(nums::add) }
        }
        res.result.forEach { ep -> ep.numberValue?.let(nums::add) }
        return nums
    }

    override suspend fun loadEpisodes(
        animeLink: String,
        extra: Map<String, String>?
    ): List<Episode> =
        tryWithSuspend(post = false, snackbar = true) {
            if (animeLink.isBlank()) return@tryWithSuspend emptyList()

            val languages = client.get("$apiUrl/$animeLink/language")
                .parsed<LanguagesResponse>().result

            val hasSub = PREFERRED_LANG in languages
            val hasDub = SECONDARY_LANG in languages

            // Sub pages and the single dub lookup run concurrently
            val (subEps, dubbedNums) = coroutineScope {
                val subDeferred = async {
                    if (hasSub) fetchAllPagesForLang(animeLink, PREFERRED_LANG) else emptyList()
                }
                val dubDeferred = async {
                    if (hasSub && hasDub) fetchDubbedNumbers(animeLink) else emptySet()
                }
                subDeferred.await() to dubDeferred.await()
            }

            if (subEps.isNotEmpty()) {
                return@tryWithSuspend subEps.map { ep ->
                    Episode(
                        number = ep.episode_string,
                        link = ep.toLink(animeLink),
                        title = ep.displayTitle(),
                        isSub = true,
                        isDub = ep.numberValue?.let { it in dubbedNums } ?: false
                    )
                }
            }

            // Fallback: show has no ja-JP episodes. Use any other language, else en-US.
            val fallbackLang = languages.firstOrNull { it != PREFERRED_LANG && it != SECONDARY_LANG }
                ?: SECONDARY_LANG.takeIf { hasDub }
                ?: return@tryWithSuspend emptyList<Episode>()

            fetchAllPagesForLang(animeLink, fallbackLang).map { ep ->
                Episode(
                    number = ep.episode_string,
                    link = ep.toLink(animeLink),
                    title = ep.displayTitle(),
                    isSub = false,
                    isDub = fallbackLang == SECONDARY_LANG
                )
            }
        } ?: emptyList()

    override suspend fun loadVideoServers(
        episodeLink: String,
        extra: Map<String, String>?
    ): List<VideoServer> =
        tryWithSuspend(post = false, snackbar = true) {
            if (episodeLink.isBlank()) return@tryWithSuspend emptyList()

            client.get("$apiUrl/$episodeLink").parsed<ServersResponse>().servers.map { server ->
                VideoServer(
                    name = server.name,
                    embed = FileUrl(server.src),
                    extraData = null
                )
            }
        } ?: emptyList()

    override suspend fun getVideoExtractor(server: VideoServer): VideoExtractor = KickAssAnimeExtractor(server)

    companion object {
        private const val PREFERRED_LANG = "ja-JP"
        private const val SECONDARY_LANG = "en-US"
    }

    private fun EpisodeItem.toLink(animeLink: String) = "$animeLink/episode/ep-$episode_string-$slug"

    private fun EpisodeItem.displayTitle() =
        title?.trim()?.takeIf { it.isNotEmpty() } ?: "Episode $episode_string"

    @Serializable
    private data class Poster(val url: String = "")

    @Serializable
    private data class ShowItem(
        val title: String = "",
        val title_en: String? = null,
        val slug: String,
        val poster: Poster = Poster()
    )

    @Serializable
    private data class SearchResponse(val result: List<ShowItem> = emptyList())

    @Serializable
    private data class LanguagesResponse(val result: List<String> = emptyList())

    @Serializable
    private data class EpisodeItem(
        val episode_string: String,
        val episode_number: Double? = null,
        val title: String? = null,
        val slug: String
    ) {
        val numberValue: Double?
            get() = episode_number ?: episode_string.toDoubleOrNull()
    }

    @Serializable
    private data class PageItem(
        val number: Int? = null,
        val eps: List<JsonElement> = emptyList()
    )

    @Serializable
    private data class EpisodesResponse(
        val pages: List<PageItem> = emptyList(),
        val result: List<EpisodeItem> = emptyList()
    )

    @Serializable
    private data class ServerItem(val name: String, val src: String)

    @Serializable
    private data class ServersResponse(val servers: List<ServerItem> = emptyList())
}