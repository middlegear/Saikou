package ani.saikou.parsers

import ani.saikou.BuildConfig
import java.io.Serializable

/**
 * Used to extract videos from a specific video host,
 *
 * A new instance is created for every embeds/iframes of that Episode
 * **/

abstract class VideoExtractor : Serializable {
    abstract val server: VideoServer
    open val torrentSource: Boolean = false
    var videos: List<Video> = listOf()
    var subtitles: List<Subtitle> = listOf()



    open val  apiKey:String=BuildConfig.MY_CUSTOM_API_KEY


    /** Separate audio tracks shared by all videos from this extractor (e.g. Bilibili .m4s) */
    var audioTracks: List<AudioTrack> = listOf()

    /**
     * Extracts videos, subtitles & audio tracks from the embed
     *
     * returns a container containing everything
     * **/
    abstract suspend fun extract(): VideoContainer

    /**
     * Loads videos, subtitles & audio tracks from a given Url
     *
     * & returns itself with the data loaded
     * **/
    open suspend fun load(): VideoExtractor {
        extract().also {
            videos = it.videos
            subtitles = it.subtitles
            audioTracks = it.audioTracks
            return this
        }
    }

    /**
     * Gets called when a Video from this extractor starts playing
     *
     * Useful for Extractor that require Polling
     * **/
    open suspend fun onVideoPlayed(video: Video?) {}

    /**
     * Called when a particular video has been stopped playing
     **/
    open suspend fun onVideoStopped(video: Video?) {}
}
