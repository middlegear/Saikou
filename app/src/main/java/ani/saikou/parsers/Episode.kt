package ani.saikou.parsers

import ani.saikou.FileUrl
import java.io.Serializable

data class Episode(
    /**
     * Number of the Episode in "String",
     *
     * useful in cases where episode is not a number
     */
    val number: String,

    /**
     * Link that links to the episode page containing videos
     */
    val link: String,

    //Self-Descriptive
    val title: String? = null,
    val thumbnail: FileUrl? = null,
    val description: String? = null,
    val isFiller: Boolean = false,
    val isSub: Boolean = false,
    val isDub: Boolean = false,

    /**
     * In case, you want to pass extra data
     */
    val extra: Map<String, String>? = null,
) {
    constructor(
        number: String,
        link: String,
        title: String? = null,
        thumbnail: String,
        description: String? = null,
        isFiller: Boolean = false,
        isSub: Boolean = false,
        isDub: Boolean = false,
        extra: Map<String, String>? = null
    ) : this(number, link, title, FileUrl(thumbnail), description, isFiller, isSub, isDub, extra)
}
