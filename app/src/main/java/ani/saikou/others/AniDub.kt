package ani.saikou.others

import ani.saikou.client
import ani.saikou.media.Media
import ani.saikou.media.anime.Episode
import ani.saikou.tryWithSuspend
import kotlinx.serialization.Serializable

object AniDub {

    @Serializable
    data class Response(
        val dub: DubInfo? = null,
        val dubs: List<DubInfo> = emptyList()
    )

    @Serializable
    data class DubInfo(
        val language: String? = null,
        val status: String? = null,
        val confidence: Double? = null,
        val dubbedEpisodes: Int? = null
    )

    suspend fun getEnglishDub(media: Media): DubInfo? = tryWithSuspend {
        val url = "https://api.anidub.moe/v1/anime/${media.id}?language=en"
        val res = client.get(url, timeout = 20L).parsed<Response>()
        res.dubs.firstOrNull { it.language == "en" }
            ?: res.dub?.takeIf { it.language == "en" }
    }

    private fun isDubbed(info: DubInfo?, number: String): Boolean {
        info ?: return false
        if (info.status.equals("none", true)) return false
        val count = info.dubbedEpisodes ?: return false
        if (count <= 0) return false
        val num = number.toFloatOrNull() ?: return false
        return num <= count
    }

    /**
     * Fills sub/dub from the API only when the source did NOT report audio info.
     * If the source reported anything, the source wins and this does nothing.
     */
    fun applyTo(ep: Episode, info: DubInfo?) {
        if (ep.audioFromSource) return
        ep.isSub = true // assume that everything is subbed
        ep.isDub = isDubbed(info, ep.number)
    }
}