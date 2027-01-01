package ani.saikou.parsers

import ani.saikou.Lazier
import ani.saikou.lazyList
import ani.saikou.parsers.manga.*

object MangaSources : MangaReadSources() {
    override val list: List<Lazier<BaseParser>> = lazyList(

        "MangaK" to ::MangaK,
        "WeebCentral" to ::WeebCentral,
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
    override val list = (aList + MangaSources.list).mapIndexed { index, parser -> parser.copy(sourceId = index) }
}
