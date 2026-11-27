package ani.saikou.subcriptions.manga

import android.content.Context

import ani.saikou.parsers.HMangaSources
import ani.saikou.parsers.MangaChapter
import ani.saikou.parsers.MangaParser
import ani.saikou.parsers.ShowResponse
import ani.saikou.parsers.loadShowResponseJson

object MangaParserAdapter {

    private val chapterNumRegex =
        Regex("""(?:ch(?:apter)?\.?\s*)?(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)

    fun parseChapterNumber(chapter: MangaChapter): Float {
        chapter.number.toFloatOrNull()?.let { return it }
        chapterNumRegex.findAll(chapter.number)
            .mapNotNull { it.groupValues.getOrNull(1)?.toFloatOrNull() }
            .lastOrNull()
            ?.let { return it }

        val titleOrDesc = chapter.title.orEmpty() + " " + chapter.description.orEmpty()
        return chapterNumRegex.findAll(titleOrDesc)
            .mapNotNull { it.groupValues.getOrNull(1)?.toFloatOrNull() }
            .lastOrNull()
            ?: 0f
    }

    fun resolveParser(saveName: String): MangaParser? {
        if (saveName.isBlank()) return null

        for (lazier in HMangaSources.list) {
            val instance = lazier.get.value as? MangaParser ?: continue
            if (instance.saveName == saveName || instance.name == saveName) {
                return instance
            }
        }
        return null

    }

    suspend fun loadChaptersForSubscription(
        context: Context,
        mediaId: Int,
        saveName: String
    ): Pair<MangaParser, List<MangaChapter>>? {
        val parser = resolveParser(saveName) ?: return null
        val savedResponse: ShowResponse? = loadShowResponseJson("${saveName}_$mediaId", context)
        if (savedResponse == null || savedResponse.link.isBlank()) return null

        val chapters = parser.loadChapters(savedResponse.link, savedResponse.extra)
        return parser to chapters
    }
}