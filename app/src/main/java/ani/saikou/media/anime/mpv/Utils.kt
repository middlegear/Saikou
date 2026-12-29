package ani.saikou.media.anime.mpv

import android.util.Log
import ani.saikou.parsers.Subtitle
import `is`.xyz.mpv.MPVNode


enum class PlaybackState {
    IDLE,      // Player init
    BUFFERING, // Playing, but waiting for network/cache to catch up
    PLAYING,   // Actively playing
    PAUSED,    // Media loaded, playback paused by user
    RETRY, // Stream could not be reopened automatically
    ENDED, // Media playback reached the end

}


enum class AudioChannels(val title: String, val property: String, val value: String) {
    Auto("Auto", "audio-channels", "auto-safe"),
    Mono("Mono", "audio-channels", "mono"),
    Stereo("Stereo", "audio-channels", "stereo"),
    Surround51("5.1 Surround", "audio-channels", "5.1,stereo"),
}

enum class VideoScaleMode {
    FIT,
    STRETCH,
    CROP,
    ZOOM,
    ORIGINAL
}

enum class Decoder(val title: String, val value: String) {
    AutoCopy("AutoCopy", "auto-copy"),
    Auto("Auto", "auto"),
    SW("SW", "no"),
    HW("HW", "mediacodec-copy"),
    HWPlus("HW+", "mediacodec"),
}


data class AudioTrack(
    val id: Int,
    val name: String,
    val language: String? = null,
    val codec: String? = null,
    val channels: Int? = null,
    val isDefault: Boolean = false,
    val isSelected: Boolean = false
)

data class SubtitleTrack(
    val id: Int,
    val name: String,
    val language: String?,
    val codec: String? = null,
    val isDefault: Boolean = false,
    val isSelected: Boolean = false,
    val isForced: Boolean = false,
    val isExternal: Boolean = false,
)

data class ExternalSubtitle(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val language: String? = null,
    val label: String? = null
)

data class VideoTrack(
    val id: Int,
    val name: String,
    val codec: String? = null,
    val resolution: String? = null,
    val isSelected: Boolean = false
)

data class ExternalAudio(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val label: String? = null,
    val language: String? = null
)


data class Chapter(
    val index: Int,
    val title: String,
    val startMs: Long,
    val endMs: Long? = null
) {

   val isOpening: Boolean
        get() = title.matches(OPENING_REGEX)

    val isEnding: Boolean
        get() = title.matches(ENDING_REGEX)

    val isRecap: Boolean
        get() = title.matches(RECAP_REGEX)

    val isPreview: Boolean
        get() = title.matches(PREVIEW_REGEX)

    val isSkippable: Boolean
        get() = isOpening || isEnding || isRecap || isPreview

    fun contains(positionMs: Long): Boolean =
        positionMs >= startMs && (endMs == null || positionMs < endMs)

    private companion object {
        val OPENING_REGEX = Regex("(?i)^\\s*(op|opening|intro)(\\s*\\d+)?\\b.*")
        val ENDING_REGEX = Regex("(?i)^\\s*(ed|ending|outro|credits)(\\s*\\d+)?\\b.*")
        val RECAP_REGEX = Regex("(?i)^\\s*(recap|previously)\\b.*")
        val PREVIEW_REGEX = Regex("(?i)^\\s*(preview|next( episode)?)\\b.*")
    }
}

class TrackLanguage(val name: String, vararg val codes: String) {
    val code = codes.first()
    private val nativeName = java.util.Locale.forLanguageTag(code).let { it.getDisplayLanguage(it) }
    private val pattern = Regex(
        (codes.toList() + listOf(name, nativeName)).filter { it.isNotBlank() }.joinToString("|") {
            "(?<![\\p{L}])" + Regex.escape(it) + "(?![\\p{L}])"
        }, RegexOption.IGNORE_CASE
    )

    fun matches(value: String?): Boolean = value != null && pattern.containsMatchIn(value)
}

object TrackParser {

    fun parseTrackList(node: MPVNode?): Triple<List<AudioTrack>, List<SubtitleTrack>, List<VideoTrack>> {
        val audio = mutableListOf<AudioTrack>()
        val subtitle = mutableListOf<SubtitleTrack>()
        val video = mutableListOf<VideoTrack>()

        val array = node?.asArray() ?: return Triple(emptyList(), emptyList(), emptyList())

        for (trackNode in array) {
            val map = trackNode.asMap() ?: continue
            val type = map["type"]?.asString() ?: continue
            val id = map["id"]?.asInt()?.toInt() ?: continue

            val lang = map["lang"]?.asString()
            val codec = map["codec"]?.asString()
            val isDefault = map["default"]?.asBoolean() ?: false
            val isSelected = map["selected"]?.asBoolean() ?: false
            val isForced = map["forced"]?.asBoolean() ?: false
            val isExternal = map["external"]?.asBoolean() ?: false

            when (type) {
                "audio" -> {
                    val channels = map["demux-channel-count"]?.asInt()?.toInt()
                        ?: map["audio-channels"]?.asInt()?.toInt()
                        ?: map["channels"]?.asInt()?.toInt()

                    val channelLayout = map["channel-layout"]?.asString()
                    val sampleRate = map["demux-samplerate"]?.asInt()?.toInt()
                    val bitrate = map["demux-bitrate"]?.asInt()?.toLong()
                        ?: map["codec-bitrate"]?.asInt()?.toLong()
                    val codecProfile = map["codec-profile"]?.asString()

                    val langName = langCodeToName(lang) ?: map["title"]?.asString()?.takeIf { it.isNotBlank() } ?: run {
                        val metadata = map["metadata"]?.asMap()
                        val comment = metadata?.get("comment")?.asString()
                        if (!comment.isNullOrBlank()) comment.trim()
                        else lang?.uppercase() ?: "Unknown"
                    }

                    val channelStr = when {
                        channelLayout?.contains("5.1", ignoreCase = true) == true -> "5.1 Surround"
                        channelLayout?.contains("7.1", ignoreCase = true) == true -> "7.1 Surround"
                        channelLayout?.contains("stereo", ignoreCase = true) == true -> "Stereo"
                        channelLayout?.contains("mono", ignoreCase = true) == true -> "Mono"
                        channels == 1 -> "Mono"
                        channels == 2 -> "Stereo"
                        channels == 6 -> "5.1 Surround"
                        channels == 8 -> "7.1 Surround"
                        else -> if (channels != null) "${channels}ch" else "Unknown"
                    }

                    val codecStr = buildString {
                        append(codec?.uppercase() ?: "AAC")
                        if (!codecProfile.isNullOrBlank()) append(" [$codecProfile]")
                    }

                    val sampleRateStr = sampleRate?.let {
                        if (it >= 1000) "${it / 1000}kHz" else "${it}Hz"
                    }

                    val bitrateStr = bitrate?.let {
                        val kbps = it / 1000
                        if (kbps > 0) "${kbps}kbps" else null
                    }

                    val details = listOfNotNull(codecStr, channelStr, sampleRateStr, bitrateStr)
                        .joinToString(" · ")
                    val name = "$langName ($details)"

                    audio.add(
                        AudioTrack(
                            id = id,
                            name = name,
                            language = lang?.takeUnless { it.isBlank() || it.equals("und", true) },
                            codec = codec,
                            channels = channels,
                            isDefault = isDefault,
                            isSelected = isSelected
                        )
                    )
                    Log.d("TrackParser", "Parsed AudioTrack → id=$id name=$name channels=$channels layout=$channelLayout")
                }

                "sub" -> {
                    val metadata = map["metadata"]?.asMap()
                    val comment = metadata?.get("comment")?.asString()
                    val title = map["title"]?.asString()

                    val langName = langCodeToName(lang)

                    val codecStr = when (codec?.lowercase()) {
                        "webvtt" -> "WebVTT"
                        "ass", "ssa" -> "ASS"
                        "subrip", "srt" -> "SRT"
                        "dvd_subtitle", "dvdsub" -> "DVD Sub"
                        "hdmv_pgs_subtitle", "pgssub" -> "PGS"
                        "mov_text" -> "MOV Text"
                        else -> codec?.uppercase()
                    }

                    val name = when {
                        !title.isNullOrBlank() -> title.trim()
                        !comment.isNullOrBlank() -> comment.trim()
                        langName != null -> langName
                        !lang.isNullOrBlank() -> lang.uppercase()
                        else -> "Subtitle $id"
                    }

                    val tags = listOfNotNull(
                        codecStr,
                        if (isExternal) "External" else null,
                        if (isForced) "Forced" else null,
                        if (isDefault) "Default" else null
                    )

                    val displayName =
                        if (tags.isNotEmpty()) "$name · ${tags.joinToString(" · ")}" else name

                    subtitle.add(
                        SubtitleTrack(
                            id = id,
                            name = displayName,
                            language = lang,
                            codec = codec,
                            isDefault = isDefault,
                            isSelected = isSelected,
                            isForced = isForced,
                            isExternal = isExternal,
                        )
                    )
                    Log.d("TrackParser", "Parsed Subtitle → id=$id name=$displayName")
                }

                "video" -> {
                    val width = map["demux-w"]?.asInt()?.toInt() ?: 0
                    val height = map["demux-h"]?.asInt()?.toInt() ?: 0
                    val fps = map["demux-fps"]?.asDouble()
                    val bitrate = map["demux-bitrate"]?.asInt()?.toLong()
                        ?: map["codec-bitrate"]?.asInt()?.toLong()
                    val codecProfile = map["codec-profile"]?.asString()

                    val resolution = if (width > 0 && height > 0) "${width}x$height" else null

                    val heightLabel = heightToLabel(height)

                    val codecStr = buildString {
                        append(codec?.uppercase() ?: "H264")
                        if (!codecProfile.isNullOrBlank()) append(" [$codecProfile]")
                    }

                    val fpsStr = fps?.let {
                        val rounded = Math.round(it * 10) / 10.0
                        if (rounded == rounded.toLong().toDouble()) "${rounded.toLong()}fps" else "${rounded}fps"
                    }

                    val bitrateStr = bitrate?.let {
                        val kbps = it / 1000
                        if (kbps > 0) "${kbps}kbps" else null
                    }

                    val details = listOfNotNull(codecStr, fpsStr, bitrateStr).joinToString(" · ")
                    val name =
                        if (heightLabel != null) "$heightLabel · $details" else details.ifEmpty { "Video $id" }

                    video.add(
                        VideoTrack(
                            id = id,
                            name = name,
                            codec = codec,
                            resolution = resolution,
                            isSelected = isSelected
                        )
                    )
                    Log.d("TrackParser", "Parsed VideoTrack → id=$id name=$name")
                }
            }
        }

        return Triple(audio, subtitle, video)
    }


    fun parseEditionList(node: MPVNode?, currentEdition: Int?): List<VideoTrack> {
        val array = node?.asArray() ?: return emptyList()
        val resRegex = Regex("(\\d{3,4})x(\\d{3,4})")
        val bitrateRegex = Regex("Bitrate:\\s*([\\d.]+)\\s*(kbps|Mbps)", RegexOption.IGNORE_CASE)
        val codecRegex = Regex("\\((\\w+)")
        val fpsRegex = Regex("([\\d.]+)\\s*fps", RegexOption.IGNORE_CASE)

        return array.mapNotNull { n ->
            val map = n.asMap() ?: return@mapNotNull null
            val editionId = map["id"]?.asInt()?.toInt() ?: return@mapNotNull null
            val title = map["title"]?.asString().orEmpty()

            val bitrateMatch = bitrateRegex.find(title) ?: return@mapNotNull null

            val res = resRegex.find(title)
            val width = res?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val height = res?.groupValues?.get(2)?.toIntOrNull() ?: 0

            val bitrateStr = bitrateMatch.let {
                val value = it.groupValues[1].toDoubleOrNull() ?: return@let null
                if (it.groupValues[2].equals("Mbps", ignoreCase = true)) {
                    "${(value * 1000).toInt()}kbps"
                } else {
                    "${value.toInt()}kbps"
                }
            }

            val fpsStr = fpsRegex.find(title)?.groupValues?.get(1)?.toDoubleOrNull()?.let {
                val rounded = Math.round(it * 10) / 10.0
                if (rounded == rounded.toLong().toDouble()) "${rounded.toLong()}fps" else "${rounded}fps"
            }

            val codec = codecRegex.find(title)?.groupValues?.get(1)

            val label = heightToLabel(height) ?: title.ifBlank { "Quality ${editionId + 1}" }
            val details = listOfNotNull(codec?.uppercase(), fpsStr, bitrateStr).joinToString(" · ")
            val name = if (details.isNotEmpty() && height > 0) "$label · $details" else label

            height to VideoTrack(
                id = editionId + 1,
                name = name,
                codec = codec,
                resolution = if (width > 0 && height > 0) "${width}x$height" else null,
                isSelected = currentEdition != null && currentEdition == editionId
            )
        }.sortedByDescending { it.first }.map { it.second }
    }


    fun parseChapterList(node: MPVNode?, durationMs: Long): List<Chapter> {
        val array = node?.asArray() ?: return emptyList()

        val raw = array.mapIndexedNotNull { i, n ->
            val map = n.asMap() ?: return@mapIndexedNotNull null
            val time = map["time"]?.asDouble() ?: return@mapIndexedNotNull null
            val title = map["title"]?.asString()?.trim().takeUnless { it.isNullOrBlank() }
                ?: "Chapter ${i + 1}"
            Triple(i, title, (time * 1000).toLong())
        }

        return raw.mapIndexed { idx, (i, title, start) ->
            val end = raw.getOrNull(idx + 1)?.third
                ?: durationMs.takeIf { it > start }
            Chapter(index = i, title = title, startMs = start, endMs = end)
        }
    }

    private fun heightToLabel(height: Int): String? = when {
        height >= 2160 -> "4K"
        height >= 1440 -> "1440p"
        height >= 1080 -> "1080p"
        height >= 720 -> "720p"
        height >= 480 -> "480p"
        height >= 360 -> "360p"
        height > 0 -> "${height}p"
        else -> null
    }

    val languages = listOf(
        TrackLanguage("Japanese", "ja", "jpn", "jp"),
        TrackLanguage("English", "en", "eng"),
        TrackLanguage("Chinese", "zh", "zho", "chi"),
        TrackLanguage("Korean", "ko", "kor"),
        TrackLanguage("French", "fr", "fra", "fre"),
        TrackLanguage("Spanish", "es", "spa"),
        TrackLanguage("German", "de", "deu", "ger"),
        TrackLanguage("Russian", "ru", "rus"),
        TrackLanguage("Italian", "it", "ita"),
        TrackLanguage("Portuguese", "pt", "por"),
        TrackLanguage("Arabic", "ar", "ara"),
        TrackLanguage("Hindi", "hi", "hin"),
        TrackLanguage("Thai", "th", "tha"),
        TrackLanguage("Vietnamese", "vi", "vie"),
        TrackLanguage("Malay", "ms", "msa", "may"),
        TrackLanguage("Indonesian", "id", "ind"),
        TrackLanguage("Turkish", "tr", "tur"),
        TrackLanguage("Polish", "pl", "pol"),
        TrackLanguage("Czech", "cs", "ces", "cze"),
        TrackLanguage("Hungarian", "hu", "hun"),
        TrackLanguage("Dutch", "nl", "nld", "dut"),
        TrackLanguage("Swedish", "sv", "swe"),
        TrackLanguage("Norwegian", "no", "nor"),
        TrackLanguage("Danish", "da", "dan"),
        TrackLanguage("Finnish", "fi", "fin"),
        TrackLanguage("Hebrew", "he", "heb"),
        TrackLanguage("Ukrainian", "uk", "ukr"),
        TrackLanguage("Romanian", "ro", "ron", "rum"),
        TrackLanguage("Bulgarian", "bg", "bul"),
        TrackLanguage("Croatian", "hr", "hrv"),
        TrackLanguage("Slovak", "sk", "slk", "slo"),
        TrackLanguage("Greek", "el", "ell", "gre"),
    )

    fun language(lang: String?): TrackLanguage? {
        if (lang.isNullOrBlank()) return null
        val code = lang.trim().lowercase().substringBefore('-').substringBefore('_')
        return languages.firstOrNull { code in it.codes } ?: languages.firstOrNull { it.matches(lang) }
    }

    fun langCodeToName(lang: String?): String? = language(lang)?.name
}

data class PendingMediaState(
    val videoUrl: String,
    val headers: Map<String, String>,
    val startPositionMs: Long,
    val audioTracks: List<ExternalAudio>,
    val subtitles: List<ExternalSubtitle>,
    val perFileOptions: String? = null
)

data class PlayerEpisodeUiState(
    val mainTitle: String = "",
    val episodeTitle: String = "",
    val episodeTitles: List<String> = emptyList(),
    val description:String ? = null,
    val currentEpisodeIndex: Int = 0,
    val subtitleTracks: List<Subtitle> = listOf(),
    val audioTracks: List<AudioTrack> = listOf(),
    var hasNextEpisode: Boolean = false,
    var hasPreviousEpisode: Boolean = false,
    val backdropUrl: String? = null,
    val logo: String? = null,
)

data class PlayerScreenActions(
    val onClose: () -> Unit,
    val onNextEpisode: () -> Unit,
    val onPreviousEpisode: () -> Unit,
    val onSourceClick: () -> Unit,
)

data class TrackEpisode(
    val state: PlaybackState,
    val duration: Long,
    val currentPosition: Long,
    val hasNextEpisode: Boolean,

    )