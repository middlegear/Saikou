package ani.saikou.parsers

import ani.saikou.FileUrl
import java.io.Serializable

data class AudioTrack(
    /** Direct URL to the audio file/segment */
    val url: String,

    /** Audio bitrate in kbps (e.g. 184, 128, 64) */
    val bitrate: String? = null,

    /** Language of the audio (e.g. "Japanese", "English") */
    val language: String? = null,

    /** Optional note (e.g. "Highest", "Commentary") */
    val note: String? = null,

    /** Optional headers required for this audio URL */
    val headers: Map<String, String>? = null
) : Serializable {
    constructor(
        url: String,
        bitrate: String? = null,
        language: String? = null,
        note: String? = null
    )
            : this(url, bitrate, language, note, null)
}

/**
 * A simple class containing name, link & extraData of the embed
 * */
data class VideoServer(
    val name: String,
    val embed: FileUrl,
    val extraData: Map<String, String>? = null,
) : Serializable {
    constructor(name: String, embedUrl: String, extraData: Map<String, String>? = null)
            : this(name, FileUrl(embedUrl), extraData)
}

/**
 * A Container for keeping videos, subtitles and shared audio tracks
 * */
data class VideoContainer(
    val videos: List<Video>,
    val subtitles: List<Subtitle> = listOf(),
    val audioTracks: List<AudioTrack> = listOf()
) : Serializable

/**
 * The Class which contains all the information about a Video
 * */
data class Video(
    /**
     * Will represent quality to user in form of "${quality}p" (1080p)
     *
     * If quality is null → "Unknown Quality"
     * If format is M3U8 and quality is null → "Multi Quality"
     * */
    val quality: Int?,

    /**
     * Mime type / Format of the video
     *
     * CONTAINER → Mp4 & Mkv (shows download button)
     * M3U8 / DASH → streaming playlists
     * */
    val format: VideoType,

    /**
     * The direct url to the Video
     *
     * Supports mp4, mkv, dash & m3u8
     * */
    val file: FileUrl,

    /**
     * File size in MB, use getSize(url) to calculate
     *
     * No need to set it on M3U8 links
     * */
    val size: Double? = null,

    /**
     * In case you want to show extra notes to the User
     *
     * Ex: "Backup", "Akamai", "Fast"
     * */
    val extraNote: String? = null,
) : Serializable {

    constructor(
        quality: Int? = null,
        videoType: VideoType,
        url: String,
        size: Double?,
        extraNote: String? = null
    )
            : this(quality, videoType, FileUrl(url), size, extraNote)

    constructor(quality: Int? = null, videoType: VideoType, url: String, size: Double?)
            : this(quality, videoType, FileUrl(url), size)

    constructor(quality: Int? = null, videoType: VideoType, url: String)
            : this(quality, videoType, FileUrl(url))
}

/**
 * The Class which contains the link to a subtitle file of a specific language
 * */
/**
 * The Class which contains the link to a subtitle file of a specific language
 * */
data class Subtitle(
    val language: String,
    val file: FileUrl,
    val type: SubtitleType = SubtitleType.VTT,
    val headers: Map<String, String>? = null,
    val isDefault: Boolean = false // Added default field here
) : Serializable {
    constructor(
        language: String,
        url: String,
        type: SubtitleType = SubtitleType.VTT,
        headers: Map<String, String>? = null,
        isDefault: Boolean = false
    ) : this(language, FileUrl(url), type, headers, isDefault)

    // Secondary constructor to maintain backwards compatibility for existing parser modules
    constructor(
        language: String,
        url: String,
        type: SubtitleType = SubtitleType.VTT,
        headers: Map<String, String>? = null
    ) : this(language, FileUrl(url), type, headers, false)
}
enum class VideoType {
    CONTAINER, M3U8, DASH
}

enum class SubtitleType {
    VTT, ASS, SRT
}
