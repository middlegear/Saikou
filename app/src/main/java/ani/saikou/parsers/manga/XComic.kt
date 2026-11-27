package ani.saikou.parsers.manga

import ani.saikou.FileUrl
import ani.saikou.client
import ani.saikou.parsers.MangaChapter
import ani.saikou.parsers.MangaImage
import ani.saikou.parsers.MangaParser
import ani.saikou.parsers.ShowResponse
import ani.saikou.tryWithSuspend
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
class XComic : MangaParser() {

    override val name: String = "Xcomic"
    override val saveName = "xcomic"
    override val hostUrl: String = "https://xcomic.me"

    override suspend fun search(query: String): List<ShowResponse> = tryWithSuspend {
        if (query.isBlank()) return@tryWithSuspend emptyList()

        val results = mutableListOf<ShowResponse>()

        for (page in 1..MAX_PAGES) {
            val doc = client.get(
                "$hostUrl/search",
                params = mapOf("word" to query, "sortby" to "score", "page" to page.toString())
            ).document
            if (doc.baseUri().isBlank()) doc.setBaseUri(hostUrl)

            val pageItems = parseSearchResults(doc)
            if (pageItems.isEmpty()) break

            results += pageItems
        }

        results.distinctBy { it.link }
    } ?: emptyList()

    override suspend fun loadChapters(
        mangaLink: String,
        extra: Map<String, String>?
    ): List<MangaChapter> = tryWithSuspend {
        if (mangaLink.isBlank()) return@tryWithSuspend emptyList()

        val titleDoc = client.get(mangaLink).document
        if (titleDoc.baseUri().isBlank()) titleDoc.setBaseUri(hostUrl)

        val sourceUrl = pickBestSource(titleDoc) ?: return@tryWithSuspend emptyList()

        val firstDoc = client.get(sourceUrl, params = mapOf("page" to "1")).document
        if (firstDoc.baseUri().isBlank()) firstDoc.setBaseUri(hostUrl)

        val items = parseChapterRows(firstDoc).toMutableList()

        val footer =
            SHOWING.find(firstDoc.selectFirst("div:containsOwn(Showing)")?.text().orEmpty())
        val total = footer?.groupValues?.get(3)?.replace(",", "")?.toIntOrNull() ?: 0
        val perPage = footer?.groupValues?.get(2)?.replace(",", "")?.toIntOrNull()
            ?.let { it - (footer.groupValues[1].replace(",", "").toIntOrNull() ?: 0) + 1 }
            ?: 20

        val totalPages =
            if (total > 0) ((total + perPage - 1) / perPage).coerceAtMost(MAX_PAGES) else 1


        if (totalPages > 1) {
            val more = (2..totalPages).map { page ->
                tryWithSuspend {
                    val pageDoc =
                        client.get(sourceUrl, params = mapOf("page" to page.toString())).document
                    if (pageDoc.baseUri().isBlank()) pageDoc.setBaseUri(hostUrl)
                    parseChapterRows(pageDoc)
                } ?: emptyList()
            }
            items += more.flatten()
        }

        items
            .groupBy { it.number ?: it.link }
            .map { (_, dupes) -> dupes.maxBy { it.fallbackName.length } }
            .sortedBy { it.number?.toFloatOrNull() ?: Float.MAX_VALUE }
            .map {
                MangaChapter(
                    number = it.number ?: it.fallbackName,
                    link = it.link,
                    title = it.title
                )
            }
    } ?: emptyList()

    override suspend fun loadImages(chapterLink: String): List<MangaImage> = tryWithSuspend {
        if (chapterLink.isBlank()) return@tryWithSuspend emptyList()

        val html = client.get(chapterLink).text

        val fromState = IMAGE_URLS_STATE.find(html)?.groupValues?.get(1)
            ?.let { extractUrlsFromState(it) }

        if (!fromState.isNullOrEmpty()) {
            return@tryWithSuspend fromState.map {
                MangaImage(
                    url = FileUrl(
                        url = it, headers = mapOf("Referer" to "$hostUrl/"),
                    )
                )
            }
        }

        val fallback = FALLBACK_WEBP.findAll(html)
            .map { it.value }
            .distinct()
            .filter { it.contains("/_f/") }
            .toList()

        fallback.map { MangaImage(it) }
    } ?: emptyList()

    private fun parseSearchResults(doc: Document): List<ShowResponse> =
        doc.select("div.border-b:has(a[href^=/title/])").mapNotNull { card ->
            val titleA = card.selectFirst("a.link[href^=/title/]") ?: return@mapNotNull null
            val title = titleA.text().trim()
            val href = titleA.attr("abs:href")
            if (title.isBlank() || href.isBlank()) return@mapNotNull null

            ShowResponse(
                name = title,
                link = href,
                coverUrl = card.selectFirst("a[href^=/title/] img")?.attr("abs:src").orEmpty()
            )
        }

    private fun parseChapterRows(doc: Element): List<ChapterItem> =
        doc.select("div[data-name=chapter-list] div.break-inside-avoid").mapNotNull { row ->
            val a = row.selectFirst("a[href^=/chapter/]") ?: return@mapNotNull null
            val fullName = a.text().trim()
            val link = a.attr("abs:href")
            if (fullName.isBlank() || link.isBlank()) return@mapNotNull null

            ChapterItem(
                number = CHAPTER_NUM.find(fullName)?.groupValues?.get(1),
                title = fullName.substringAfter(":", "").trim().ifBlank { null },
                fallbackName = fullName,
                link = link
            )
        }

    private fun pickBestSource(doc: Document): String? {
        val sources = doc.select("div.border-base-300:has(a[href^=/source/])").mapNotNull { card ->
            val flag = card.selectFirst("span.font-family-NotoColorEmoji")?.text().orEmpty()
            if (flag != "🇬🇧" && flag != "🇺🇸") return@mapNotNull null

            val link = card.selectFirst("a[href^=/source/]")?.attr("abs:href")
                ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null

            SourceInfo(
                link = link,
                follows = FOLLOWS.int(card.text()),
                missing = countMissing(card)
            )
        }

        return sources
            .sortedByDescending { it.follows }
            .minWithOrNull(compareBy { it.missing })
            ?.link
    }

    private fun countMissing(card: Element): Int {
        val label = card.selectFirst("span:matchesOwn(^missing)")?.text() ?: return 0

        MISSING_COUNT.find(label)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }

        return label.substringAfter(":").split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .sumOf { part ->
                val r = MISSING_RANGE.matchEntire(part)
                if (r != null) {
                    (r.groupValues[2].toInt() - r.groupValues[1].toInt() + 1).coerceAtLeast(1)
                } else 1
            }
    }

    private fun Regex.int(text: String): Int =
        find(text)?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull() ?: 0

    private fun extractUrlsFromState(raw: String): List<String> {
        return URL_IN_STATE.findAll(raw)
            .map { it.groupValues[1] }
            .filter { it.startsWith("http") && it.endsWith(".webp") }
            .toList()
    }

    private data class SourceInfo(val link: String, val follows: Int, val missing: Int)
    private data class ChapterItem(
        val number: String?,
        val title: String?,
        val fallbackName: String,
        val link: String
    )

    companion object {
        private const val MAX_PAGES = 100

        private val CHAPTER_NUM = Regex("""Chapter\s*(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
        private val FOLLOWS = Regex("""([\d,]+)\s+follows""")
        private val MISSING_COUNT = Regex("""missing\((\d+)\)""")
        private val MISSING_RANGE = Regex("""(\d+)\s*-\s*(\d+)""")
        private val SHOWING = Regex("""Showing\s+([\d,]+)\s+to\s+([\d,]+)\s+of\s+([\d,]+)""")

        private val IMAGE_URLS_STATE = Regex(
            """"imageUrls",\s*4,\s*\[(.*?)\]""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )

        private val URL_IN_STATE = Regex(""""(https?://[^"]+\.webp)"""")

        private val FALLBACK_WEBP = Regex("""https?://[^"'\s>]+\.webp""")
    }
}