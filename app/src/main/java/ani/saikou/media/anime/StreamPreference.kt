package ani.saikou.media.anime

import ani.saikou.parsers.Video
import ani.saikou.parsers.VideoType
import ani.saikou.parsers.VideoExtractor
import java.io.Serializable
import kotlin.math.abs

internal data class StreamPreference(
    val server: String,
    val group: String?,
    val quality: Int?,
    val format: VideoType,
    val note: String?
) : Serializable {
    data class Match(val server: String, val index: Int, val rank: Int)

    fun select(extractors: List<VideoExtractor>): Match? {
        var best: Match? = null
        var bestRank = Int.MAX_VALUE
        var bestDistance = Int.MAX_VALUE
        var bestOnServer = false
        for (extractor in extractors) {
            val name = extractor.server.name
            val sameServer = name == server
            for ((index, video) in extractor.videos.withIndex()) {
                val sameGroup = group != null && group == releaseGroup(video)
                val sameQuality = quality == video.quality && (quality != null || format == video.format)
                val sameLabel = note != null && note == label(video)
                val rank = when {
                    sameGroup && sameQuality && sameServer -> return Match(name, index, 0)
                    sameGroup && sameQuality -> 1
                    sameGroup -> 2
                    group == null && sameQuality && sameServer && (note == null || sameLabel) -> return Match(name, index, 0)
                    group == null && sameQuality && sameLabel -> 3
                    sameQuality && sameServer -> 4
                    sameQuality && (quality != null || format != VideoType.CONTAINER) -> 5
                    else -> continue
                }
                val candidateQuality = video.quality
                val distance = if (quality != null && candidateQuality != null) abs(quality - candidateQuality) else Int.MAX_VALUE
                if (rank < bestRank || rank == bestRank && (distance < bestDistance ||
                        distance == bestDistance && sameServer && !bestOnServer)) {
                    best = Match(name, index, rank)
                    bestRank = rank
                    bestDistance = distance
                    bestOnServer = sameServer
                }
            }
        }
        return best
    }

    companion object {
        private const val serialVersionUID = 1L
        private val prefix = Regex("""^\s*\[([^\]]+)]""")
        private val suffix = Regex("""-([a-z0-9_]+)\.(?:mkv|mp4)$""", RegexOption.IGNORE_CASE)
        private val metadata = Regex("""(?:[0-9a-f]{8}|[0-9]{3,4}p|HEVC|AVC|x26[45]|BD|WEB-DL|MULTI|DUAL AUDIO)""", RegexOption.IGNORE_CASE)

        fun key(mediaId: Int, source: Int) = "stream-preference-$mediaId-$source"

        fun from(server: String, video: Video) = StreamPreference(server, releaseGroup(video), video.quality, video.format, label(video))

        private fun label(video: Video): String? = video.extraNote?.trim()?.lowercase()?.takeIf {
            it.length in 1..64 && '\n' !in it && !it.contains("://") && !it.endsWith(".mkv") && !it.endsWith(".mp4")
        }

        private fun releaseGroup(video: Video): String? {
            val filename = video.extraNote?.substringBefore('\n')?.trim() ?: return null
            val tag = prefix.find(filename) ?: suffix.find(filename) ?: return null
            return tag.groupValues[1].trim().lowercase().takeIf {
                it.any(Char::isLetter) && !metadata.matches(it)
            }
        }
    }
}
