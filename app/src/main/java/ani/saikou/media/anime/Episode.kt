package ani.saikou.media.anime

import ani.saikou.FileUrl
import ani.saikou.parsers.VideoExtractor
import java.io.Serializable

data class Episode(
    val number: String,
    var link: String? = null,
    var title: String? = null,
    var desc: String? = null,
    var thumb: FileUrl? = null,
    var filler: Boolean = false,
    var isSub: Boolean = false,
    var isDub: Boolean = false,
    /** true when the scraper/source itself reported sub/dub info; the API must not override it */
    var audioFromSource: Boolean = false,
    var selectedExtractor: String? = null,
    var selectedVideo: Int = 0,
    var selectedSubtitle: Int? = -1,
    var extractors: MutableList<VideoExtractor>? = null,
    @Transient var extractorCallback: ((VideoExtractor) -> Unit)? = null,
    var allStreams: Boolean = false,
    var watched: Long? = null,
    var maxLength: Long? = null,
    var seasonNumber: Int? = null,
    var seasonEpisodeNumber: Int? = null,
    val extra: Map<String, String>? = null,
) : Serializable