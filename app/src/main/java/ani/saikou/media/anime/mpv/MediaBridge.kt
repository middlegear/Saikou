package ani.saikou.media.anime.mpv

import ani.saikou.media.Media
import ani.saikou.media.anime.Episode


object MediaBridge {
    private var activeMedia: Media? = null

    var initialEpisode: Episode? = null
        private set

    fun setMedia(media: Media, episode: Episode? = null) {
        initialEpisode = episode
        activeMedia = media
    }

    fun getMedia(): Media? {
        return activeMedia
    }

    fun clear() {
        activeMedia = null
        initialEpisode = null
    }
}