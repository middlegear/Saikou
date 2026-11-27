package ani.saikou.parsers

import ani.saikou.Lazier
import ani.saikou.lazyList
import ani.saikou.parsers.manga.*

object MangaSources : MangaReadSources() {
    override val list: List<Lazier<BaseParser>> = lazyList(

//        "AllManga" to ::AllManga,
        "MangaK" to ::MangaK,
        "WeebCentral" to ::WeebCentral,
        "MangaBall" to ::MangaBall,
        "XComic" to :: XComic,
        "MangaRead" to ::MangaRead,
        "MangaKatana" to :: MangaKatana,
        "MangaPill" to ::MangaPill,
    )
}

object HMangaSources : MangaReadSources() {
    val aList: List<Lazier<BaseParser>> = lazyList(

        "Manhwa18" to ::Manhwa18,

        )
    override val list = listOf(aList, MangaSources.list).flatten()
}
