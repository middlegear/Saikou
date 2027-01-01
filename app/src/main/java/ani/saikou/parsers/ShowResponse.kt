package ani.saikou.parsers

import ani.saikou.FileUrl
import java.io.Serializable

data class ShowResponse(
    val name: String,
    val link: String,
    val coverUrl: FileUrl,

    // Optional preloaded episodes – very useful for direct-mapped API parsers
    val episodes: List<Episode>? = emptyList(),

    // Alternative titles/synonyms – improves search matching and display
    val otherNames: List<String> = emptyList(),

    // Total number of episodes/chapters (if known from search)
    val total: Int? = null,

    // Extra arbitrary data (e.g. season, year, dub/sub flag, etc.)
    val extra: Map<String, String>? = null
) : java.io.Serializable {

    constructor(
        name: String,
        link: String,
        coverUrl: String,
        episodes: List<Episode>? = null,
        otherNames: List<String> = emptyList(),
        total: Int? = null,
        extra: Map<String, String>? = null
    ) : this(name, link, FileUrl(coverUrl), episodes, otherNames, total, extra)

    constructor(
        name: String,
        link: String,
        coverUrl: String,
        otherNames: List<String> = emptyList(),
        total: Int? = null,
        extra: Map<String, String>? = null
    ) : this(name, link, FileUrl(coverUrl), null, otherNames, total, extra)

    constructor(
        name: String,
        link: String,
        coverUrl: String,
        otherNames: List<String> = emptyList()
    ) : this(name, link, FileUrl(coverUrl), null, otherNames, null, null)

    constructor(
        name: String,
        link: String,
        coverUrl: String
    ) : this(name, link, FileUrl(coverUrl), null, emptyList(), null, null)
}
