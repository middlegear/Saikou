package ani.saikou.parsers.manga

import ani.saikou.FileUrl
import ani.saikou.client
import ani.saikou.parsers.MangaChapter
import ani.saikou.parsers.MangaImage
import ani.saikou.parsers.MangaParser
import ani.saikou.parsers.ShowResponse

import ani.saikou.tryWithSuspend
import com.lagradost.nicehttp.JsonAsString
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class MangaBall : MangaParser() {
    override val name = "MangaBall"
    override val saveName = "MangaBall"
    override val hostUrl = "https://mangaball.com"

    private val coverUrl: String = "https://bulbasaur.poke-black-and-white.net/covers/"

    private val jsonMapper = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun Double.formatClean(): String =
        if (this % 1.0 == 0.0) toLong().toString() else toString()

    @Serializable
    data class SearchPostRequest(
        val keyword: String,
        val page: Int = 1,
        val limit: Int = 8,
        val adult_mode: String = "all",
        val user_id: String = "demo_user"
    )

    override suspend fun search(query: String): List<ShowResponse> = tryWithSuspend {
        if (query.isBlank()) return@tryWithSuspend emptyList()

        val body = SearchPostRequest(keyword = query, page = 1)
        val jsonBody = jsonMapper.encodeToString(body)

        val response = client.post("$hostUrl/api/v1/title/search", json = JsonAsString(jsonBody))
            .parsed<SearchResponse>()
        response.data.map {
            val title = it.name ?: it.slug ?: "Unknown"
            val id = it.id
            ShowResponse(
                name = title, link = id, coverUrl = FileUrl(
                    coverUrl + (it.image?.cover?.path ?: ""),
                )
            )
        }
    } ?: emptyList()


    override suspend fun loadChapters(
        mangaLink: String,
        extra: Map<String, String>?
    ): List<MangaChapter> = tryWithSuspend {
        if (mangaLink.isBlank()) return@tryWithSuspend emptyList()

        val allItems = mutableListOf<ChapterItem>()
        var currentPage = 1
        var totalPages = 1

        while (currentPage <= totalPages) {
            val url =
                "$hostUrl/api/v1/title/chapter-listing?title_id=$mangaLink&page=$currentPage&limit=1000&group_by=chapter_number&sort_order=asc&language=en"
            val response = client.get(url).parsed<ChaptersResponse>()

            response.data?.let { allItems.addAll(it) }
            totalPages = response.pagination?.total_pages?.coerceAtLeast(1) ?: 1
            currentPage++
        }

        allItems
            .groupBy { it.chapter_number ?: it.number }
            .mapNotNull { (chapterNum, itemsForChapter) ->
                val num = chapterNum ?: return@mapNotNull null
                val bestItem =
                    itemsForChapter.maxByOrNull { it.likes ?: 0.0 } ?: return@mapNotNull null
                num to bestItem
            }
            .sortedBy { it.first }
            .map { (num, item) ->
                MangaChapter(
                    number = num.formatClean(),
                    title = item.name,
                    link = item.id ?: item._id
                )
            }
    } ?: emptyList()


    override suspend fun loadImages(chapterLink: String): List<MangaImage> = tryWithSuspend {
        if (chapterLink.isBlank()) return@tryWithSuspend emptyList()
        val url = "$hostUrl/api/v1/chapter-detail?chapter_id=$chapterLink&user_id=demo_user"

        val response = client.get(url).parsed<ImageResponse>()
        response.data?.chapter?.pages?.map {
            MangaImage(
                url = FileUrl(
                    url = it, headers = mapOf("Referer" to "$hostUrl/"),
                )
            )
        }
    } ?: emptyList()


    @Serializable
    data class SearchResponse(
        val data: List<SearchItem> = emptyList()
    )

    @Serializable
    data class SearchItem(
        val id: String,
        val name: String? = null,
        val slug: String? = null,
        val alternateName: List<String>? = emptyList(),
        val image: ImageInfo? = null
    )

    @Serializable
    data class ImageInfo(
        val cover: CoverInfo? = null
    )

    @Serializable
    data class CoverInfo(
        val path: String? = null,

        )


    @Serializable
    data class ChaptersResponse(
        val data: List<ChapterItem>? = emptyList(),
        val pagination: Pagination? = null
    )

    @Serializable
    data class ChapterItem(
        val id: String,
        val _id: String,
        val title_id: String,
        val name: String? = null,
        val number: Double? = null,
        val chapter_number: Double? = null,
        val volume: Double? = null,
        val likes: Double? = null,
        val views: Double? = null
    )

    @Serializable
    data class Pagination(
        val page: Int,
        val limit: Int,
        val total: Int? = null,
        val total_pages: Int
    )

    @Serializable
    data class ImageResponse(
        val data: ChapterImages? = null
    )

    @Serializable
    data class ChapterImages(
        val chapter: Pages
    )

    @Serializable
    data class Pages(
        val pages: List<String> = emptyList()
    )
}