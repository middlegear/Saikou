package ani.saikou.connections.anilist

import android.app.Activity
import android.util.Log
import ani.saikou.R
import ani.saikou.connections.anilist.Anilist.authorRoles
import ani.saikou.connections.anilist.Anilist.executeQuery
import ani.saikou.connections.anilist.api.FuzzyDate
import ani.saikou.connections.anilist.api.Page
import ani.saikou.connections.anilist.api.Query
import ani.saikou.checkGenreTime
import ani.saikou.checkId
import ani.saikou.connections.anilist.room.AnilistCache
import ani.saikou.connections.anilist.room.subscriptions.AiringScheduleEntity
import ani.saikou.currContext
import ani.saikou.loadData
import ani.saikou.logError
import ani.saikou.media.Author
import ani.saikou.media.Character
import ani.saikou.media.Media
import ani.saikou.media.Studio
import ani.saikou.others.MalScraper
import ani.saikou.saveData
import ani.saikou.snackString
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject
import java.util.TimeZone
import kotlin.system.measureTimeMillis

class AnilistQueries {

    suspend fun getUserData(): Boolean {
        val response: Query.Viewer?
        measureTimeMillis {
            response =
                executeQuery("""{Viewer{name options{displayAdultContent}avatar{medium}bannerImage id mediaListOptions{rowOrder animeList{sectionOrder customLists}mangaList{sectionOrder customLists}}statistics{anime{episodesWatched}manga{chaptersRead}}}}""", cache = AnilistCache.SIX_HOURS)
        }.also { println("time : $it") }

        val user = response?.data?.user
        if (user == null) {
            if (Anilist.lastErrorMessage == null) {
                snackString(currContext()?.getString(R.string.error_getting_data))
            }
            return false
        }

        Anilist.userid = user.id
        Anilist.username = user.name
        Anilist.bg = user.bannerImage
        Anilist.avatar = user.avatar?.medium
        Anilist.episodesWatched = user.statistics?.anime?.episodesWatched
        Anilist.chapterRead = user.statistics?.manga?.chaptersRead
        Anilist.adult = user.options?.displayAdultContent ?: false
        return true
    }

    suspend fun getMedia(id: Int, mal: Boolean = false): Media? {
        val response = executeQuery<Query.Media>(
            """{Media(${if (!mal) "id:" else "idMal:"}$id){id idMal status chapters episodes nextAiringEpisode{episode}type meanScore isAdult isFavourite format bannerImage coverImage{large}title{english romaji userPreferred}mediaListEntry{progress private score(format:POINT_100)status}}}""",
            force = true, mediaId = if (mal) null else id
        )
        val fetchedMedia = response?.data?.media ?: return null
        return Media(fetchedMedia)
    }

    suspend fun mediaDetails(media: Media): Media {
        media.cameFromContinue = false


        val finished = media.status == "FINISHED"
        val staticTtl = if (finished) AnilistCache.ONE_WEEK else AnilistCache.SIX_HOURS


        val userFields =
            """mediaListEntry{id status score(format:POINT_100) progress private notes repeat customLists updatedAt startedAt{year month day}completedAt{year month day}}isFavourite nextAiringEpisode{episode airingAt}"""

        // Stable once a show has finished
        val staticFields =
            """siteUrl idMal source countryOfOrigin format duration season seasonYear startDate{year month day}endDate{year month day}genres studios(isMain:true){nodes{id name siteUrl}}description trailer { site id } synonyms tags { name rank isMediaSpoiler } characters(sort:[ROLE,FAVOURITES_DESC],perPage:25,page:1){edges{role node{id image{medium}name{userPreferred}}}}relations{edges{relationType(version:2)node{id idMal mediaListEntry{progress private score(format:POINT_100) status} episodes chapters nextAiringEpisode{episode} popularity meanScore isAdult isFavourite format title{english romaji userPreferred}type status(version:2)bannerImage coverImage{large}}}}staffPreview: staff(perPage: 8, sort: [RELEVANCE, ID]) {edges{role node{id name{userPreferred}}}}recommendations(sort:RATING_DESC){nodes{mediaRecommendation{id idMal mediaListEntry{progress private score(format:POINT_100) status} episodes chapters nextAiringEpisode{episode}meanScore isAdult isFavourite format title{english romaji userPreferred}type status(version:2)bannerImage coverImage{large}}}}externalLinks{url site}"""

        val staticQuery = "{Media(id:${media.id}){id $staticFields}}"
        val userQuery = "{Media(id:${media.id}){id $userFields}}"

        fun parseStatic(response: Query.Media?) {
            val fetchedMedia = response?.data?.media ?: return

            media.source = fetchedMedia.source?.toString()
            media.countryOfOrigin = fetchedMedia.countryOfOrigin
            media.format = fetchedMedia.format?.toString()

            media.startDate = fetchedMedia.startDate
            media.endDate = fetchedMedia.endDate

            if (fetchedMedia.genres != null) {
                media.genres = arrayListOf()
                fetchedMedia.genres?.forEach { i ->
                    media.genres.add(i)
                }
            }

            media.trailer = fetchedMedia.trailer?.let { i ->
                if (i.site != null && i.site.toString() == "youtube")
                    "${i.id.toString().trim('"')}"
                else null
            }

            fetchedMedia.synonyms?.apply {
                media.synonyms = arrayListOf()
                this.forEach { i ->
                    media.synonyms.add(i)
                }
            }

            fetchedMedia.tags?.apply {
                media.tags = arrayListOf()
                this.forEach { i ->
                    if (i.isMediaSpoiler == false)
                        media.tags.add("${i.name} : ${i.rank.toString()}%")
                }
            }

            media.description = fetchedMedia.description.toString()

            if (fetchedMedia.characters != null) {
                media.characters = arrayListOf()
                fetchedMedia.characters?.edges?.forEach { i ->
                    i.node?.apply {
                        media.characters?.add(
                            Character(
                                id = id,
                                name = i.node?.name?.userPreferred,
                                image = i.node?.image?.medium,
                                banner = media.banner ?: media.cover,
                                role = when (i.role.toString()) {
                                    "MAIN" -> currContext()?.getString(R.string.main_role)
                                        ?: "MAIN"

                                    "SUPPORTING" -> currContext()?.getString(R.string.supporting_role)
                                        ?: "SUPPORTING"

                                    else -> i.role.toString()
                                }
                            )
                        )
                    }
                }
            }

            if (fetchedMedia.relations != null) {
                media.relations = arrayListOf()
                fetchedMedia.relations?.edges?.forEach { mediaEdge ->
                    val m = Media(mediaEdge)
                    media.relations?.add(m)
                    if (m.relation == "SEQUEL") {
                        media.sequel =
                            if ((media.sequel?.popularity ?: 0) < (m.popularity ?: 0)) m
                            else media.sequel
                    } else if (m.relation == "PREQUEL") {
                        media.prequel =
                            if ((media.prequel?.popularity ?: 0) < (m.popularity ?: 0)) m
                            else media.prequel
                    }
                }
                media.relations?.sortByDescending { it.popularity }
                media.relations?.sortByDescending { it.startDate?.year }
                media.relations?.sortBy { it.relation }
            }

            if (fetchedMedia.recommendations != null) {
                media.recommendations = arrayListOf()
                fetchedMedia.recommendations?.nodes?.forEach { i ->
                    i.mediaRecommendation?.apply {
                        media.recommendations?.add(Media(this))
                    }
                }
            }

            if (media.anime != null) {
                media.anime.episodeDuration = fetchedMedia.duration
                media.anime.season = fetchedMedia.season?.toString()
                media.anime.seasonYear = fetchedMedia.seasonYear

                fetchedMedia.studios?.nodes?.apply {
                    if (isNotEmpty()) {
                        val firstStudio = get(0)
                        media.anime.mainStudio = Studio(
                            firstStudio.id.toString(),
                            firstStudio.name ?: "N/A"
                        )
                    }
                }

                fetchedMedia.staff?.edges?.find { authorRoles.contains(it.role?.trim()) }?.node?.let {
                    media.anime.author = Author(
                        it.id.toString(),
                        it.name?.userPreferred ?: "N/A"
                    )
                }

                fetchedMedia.externalLinks?.forEach { i ->
                    when (i.site.lowercase()) {
                        "youtube" -> media.anime.youtube = i.url
                        "crunchyroll" -> media.crunchySlug = i.url?.split("/")?.getOrNull(3)
                        "vrv" -> media.vrvId = i.url?.split("/")?.getOrNull(4)
                    }
                }
            } else if (media.manga != null) {
                fetchedMedia.staff?.edges?.find { authorRoles.contains(it.role?.trim()) }?.node?.let {
                    media.manga.author = Author(
                        it.id.toString(),
                        it.name?.userPreferred ?: "N/A"
                    )
                }
            }

            media.shareLink = fetchedMedia.siteUrl
        }

        fun parseUser(response: Query.Media?) {
            val fetchedMedia = response?.data?.media ?: return

            val entry = fetchedMedia.mediaListEntry
            if (entry != null) {
                entry.apply {
                    media.userProgress = progress
                    media.isListPrivate = private ?: false
                    media.notes = notes
                    media.userListId = id
                    media.userScore = score?.toInt() ?: 0
                    media.userStatus = status?.toString()
                    media.inCustomListsOf = customLists?.toMutableMap()
                    media.userRepeat = repeat ?: 0
                    media.userUpdatedAt = updatedAt?.toString()?.toLong()?.times(1000)
                    media.userCompletedAt = completedAt ?: FuzzyDate()
                    media.userStartedAt = startedAt ?: FuzzyDate()
                }
            } else {
                media.isListPrivate = false
                media.userStatus = null
                media.userListId = null
                media.userProgress = null
                media.userScore = 0
                media.userRepeat = 0
                media.userUpdatedAt = null
                media.userCompletedAt = FuzzyDate()
                media.userStartedAt = FuzzyDate()
            }

            if (media.anime != null) {
                media.anime.nextAiringEpisodeTime =
                    fetchedMedia.nextAiringEpisode?.airingAt?.toLong()
            }
        }

        coroutineScope {
            val staticJob = async {
                executeQuery<Query.Media>(staticQuery, force = true, cache = staticTtl, mediaId = media.id)
            }
            val userJob = async {
                executeQuery<Query.Media>(userQuery, force = true, cache = AnilistCache.FIVE_MINUTES, mediaId = media.id)
            }
            parseStatic(staticJob.await())
            parseUser(userJob.await())
        }

        return media
    }

    suspend fun continueMedia(
        type: String,
        planned: Boolean = false,
        cache: Int? = AnilistCache.UNTIL_EDIT
    ): ArrayList<Media> {
        val returnArray = arrayListOf<Media>()
        val map = mutableMapOf<Int, Media>()
        val statuses = if (planned) "[PLANNING]" else "[CURRENT, REPEATING]"

        suspend fun fetch(): List<Media> {
            val query = """ { MediaListCollection(userId: ${Anilist.userid}, type: $type, status_in: $statuses, sort: UPDATED_TIME ) { lists { entries { progress private score(format:POINT_100) status media { id idMal type isAdult status chapters episodes nextAiringEpisode {episode} meanScore isFavourite format bannerImage coverImage{large} title { english romaji userPreferred } } } } } } """
            val response = executeQuery<Query.MediaListCollection>(query, cache = cache)

            val list = mutableListOf<Media>()
            response?.data?.mediaListCollection?.lists?.forEach { li ->
                li.entries?.reversed()?.forEach {
                    val m = Media(it)
                    m.cameFromContinue = true
                    list.add(m)
                }
            }
            return list
        }

        fetch().forEach { map[it.id] = it }

        val set = loadData<MutableSet<Int>>("continue_$type")
        if (set != null) {
            set.reversed().forEach {
                if (map.containsKey(it)) returnArray.add(map[it]!!)
            }
            for (i in map) {
                if (i.value !in returnArray) returnArray.add(i.value)
            }
        } else {
            returnArray.addAll(map.values)
        }
        return returnArray
    }

    suspend fun favMedia(anime: Boolean): ArrayList<Media> {
        var hasNextPage = true
        var page = 0

        suspend fun getNextPage(page: Int): List<Media> {
            val response =
                executeQuery<Query.User>("""{User(id:${Anilist.userid}){id favourites{${if (anime) "anime" else "manga"}(page:$page){pageInfo{hasNextPage}edges{favouriteOrder node{id idMal isAdult mediaListEntry{ progress private score(format:POINT_100) status } chapters isFavourite format episodes nextAiringEpisode{episode}meanScore isFavourite format startDate{year month day} title{english romaji userPreferred}type status(version:2)bannerImage coverImage{large}}}}}}}""", cache = AnilistCache.UNTIL_EDIT)
            val favourites = response?.data?.user?.favourites
            val apiMediaList = if (anime) favourites?.anime else favourites?.manga
            hasNextPage = apiMediaList?.pageInfo?.hasNextPage ?: false
            return apiMediaList?.edges?.mapNotNull {
                it.node?.let { i ->
                    Media(i).apply { isFav = true }
                }
            } ?: return listOf()
        }

        val responseArray = arrayListOf<Media>()
        while (hasNextPage) {
            page++
            responseArray.addAll(getNextPage(page))
        }
        return responseArray
    }

    suspend fun recommendations(): ArrayList<Media> {
        val map = mutableMapOf<Int, Media>()

        suspend fun fetchRecommendations() {
            val response =
                executeQuery<Query.Page>(
                    """ { Page(page: 1, perPage:30) { pageInfo { total currentPage hasNextPage } recommendations(sort: RATING_DESC, onList: true) { rating userRating mediaRecommendation { id idMal isAdult mediaListEntry { progress private score(format:POINT_100) status } chapters isFavourite format episodes nextAiringEpisode {episode} popularity meanScore isFavourite format title {english romaji userPreferred } type status(version: 2) bannerImage coverImage { large } } } } } """,
                    cache = AnilistCache.TWENTY_FOUR_HOURS
                )
            response?.data?.page?.apply {
                recommendations?.onEach {
                    val json = it.mediaRecommendation
                    if (json != null) {
                        val m = Media(json)
                        m.relation = json.type?.toString()
                        map[m.id] = m
                    }
                }
            }
        }

        suspend fun fetchPlanned(type: String) {
            val res =
                executeQuery<Query.MediaListCollection>(
                    """ { MediaListCollection(userId: ${Anilist.userid}, type: $type, status: PLANNING , sort: MEDIA_POPULARITY_DESC ) { lists { entries { media { id mediaListEntry { progress private score(format:POINT_100) status } idMal type isAdult popularity status(version: 2) chapters episodes nextAiringEpisode {episode} meanScore isFavourite format bannerImage coverImage{large} title { english romaji userPreferred } } } } } } """,
                    cache = AnilistCache.UNTIL_EDIT
                )
            res?.data?.mediaListCollection?.lists?.forEach { li ->
                li.entries?.forEach {
                    val m = Media(it)
                    if (m.status == "RELEASING" || m.status == "FINISHED") {
                        m.relation = it.media?.type?.toString()
                        map[m.id] = m
                    }
                }
            }
        }

        coroutineScope {
            val jobs = mutableListOf<kotlinx.coroutines.Deferred<Unit>>()
            jobs += async { fetchRecommendations() }
            jobs += async { fetchPlanned("ANIME") }
            jobs += async { fetchPlanned("MANGA") }
            jobs.awaitAll()
        }

        val list = ArrayList(map.values.toList())
        list.sortByDescending { it.meanScore }
        return list
    }

    private suspend fun bannerImage(type: String): String? {
        var image = loadData<BannerImage>("banner_$type")
        if (image == null || image.checkTime()) {
            val response =
                executeQuery<Query.MediaListCollection>("""{ MediaListCollection(userId: ${Anilist.userid}, type: $type, chunk:1,perChunk:25, sort: [SCORE_DESC,UPDATED_TIME_DESC]) { lists { entries{ media { id bannerImage } } } } } """, cache = AnilistCache.UNTIL_EDIT)
            val random = response?.data?.mediaListCollection?.lists?.mapNotNull {
                it.entries?.mapNotNull { entry ->
                    val imageUrl = entry.media?.bannerImage
                    if (imageUrl != null && imageUrl != "null") imageUrl
                    else null
                }
            }?.flatten()?.randomOrNull() ?: return null

            image = BannerImage(
                random,
                System.currentTimeMillis()
            )
            saveData("banner_$type", image)
            return image.url
        } else return image.url
    }

    suspend fun getBannerImages(): ArrayList<String?> = coroutineScope {
        val anime = async { bannerImage("ANIME") }
        val manga = async { bannerImage("MANGA") }
        arrayListOf(anime.await(), manga.await())
    }

    suspend fun getMediaLists(
        anime: Boolean,
        userId: Int,
        sortOrder: String? = null
    ): MutableMap<String, ArrayList<Media>> {
        val response =
            executeQuery<Query.MediaListCollection>("""{ MediaListCollection(userId: $userId, type: ${if (anime) "ANIME" else "MANGA"}) { lists { name isCustomList entries { status progress private score(format:POINT_100) updatedAt media { id idMal isAdult type status chapters episodes nextAiringEpisode {episode} bannerImage meanScore isFavourite format coverImage{large} startDate{year month day} title {english romaji userPreferred } } } } user { id mediaListOptions { rowOrder animeList { sectionOrder } mangaList { sectionOrder } } } } }""",
                cache = if (userId == Anilist.userid) AnilistCache.UNTIL_EDIT else AnilistCache.FIVE_MINUTES
            )
        val sorted = mutableMapOf<String, ArrayList<Media>>()
        val unsorted = mutableMapOf<String, ArrayList<Media>>()
        val all = arrayListOf<Media>()
        val allIds = arrayListOf<Int>()

        response?.data?.mediaListCollection?.lists?.forEach { i ->
            val name = i.name.toString().trim('"')
            unsorted[name] = arrayListOf()
            i.entries?.forEach {
                val a = Media(it)
                unsorted[name]?.add(a)
                if (!allIds.contains(a.id)) {
                    allIds.add(a.id)
                    all.add(a)
                }
            }
        }

        val options = response?.data?.mediaListCollection?.user?.mediaListOptions
        val mediaList = if (anime) options?.animeList else options?.mangaList
        mediaList?.sectionOrder?.forEach {
            if (unsorted.containsKey(it)) sorted[it] = unsorted[it]!!
        }
        unsorted.forEach {
            if (!sorted.containsKey(it.key)) sorted[it.key] = it.value
        }

        sorted["Favourites"] = favMedia(anime)
        sorted["Favourites"]?.sortWith(compareBy { it.userFavOrder })

        sorted["All"] = all

        val sort = sortOrder ?: options?.rowOrder
        for (i in sorted.keys) {
            when (sort) {
                "score" -> sorted[i]?.sortWith { b, a ->
                    compareValuesBy(a, b, { it.userScore }, { it.meanScore })
                }

                "title" -> sorted[i]?.sortWith(compareBy { it.userPreferredName })
                "updatedAt" -> sorted[i]?.sortWith(compareByDescending { it.userUpdatedAt })
                "release" -> sorted[i]?.sortWith(compareByDescending { it.startDate })
                "id" -> sorted[i]?.sortWith(compareBy { it.id })
            }
        }
        return sorted
    }

    suspend fun getGenresAndTags(activity: Activity): Boolean {
        var genres: ArrayList<String>? = loadData("genres_list", activity)
        var tags: Map<Boolean, List<String>>? = loadData("tags_map", activity)

        if (genres == null || tags == null) {
            coroutineScope {
                val genresJob = if (genres == null) async {
                    executeQuery<Query.GenreCollection>(
                        """{GenreCollection}""",
                        force = true,
                        useToken = false
                    )?.data?.genreCollection?.let { list ->
                        val fetched = arrayListOf<String>()
                        list.forEach { fetched.add(it) }
                        saveData("genres_list", fetched)
                        genres = fetched
                    }
                } else null

                val tagsJob = if (tags == null) async {
                    executeQuery<Query.MediaTagCollection>(
                        """{ MediaTagCollection { name isAdult } }""",
                        force = true
                    )?.data?.mediaTagCollection?.let { list ->
                        val adult = mutableListOf<String>()
                        val good = mutableListOf<String>()
                        list.forEach { node ->
                            if (node.isAdult == true) adult.add(node.name)
                            else good.add(node.name)
                        }
                        val fetched = mapOf(true to adult, false to good)
                        saveData("tags_map", fetched)
                        tags = fetched
                    }
                } else null

                genresJob?.await()
                tagsJob?.await()
            }
        }
        return if (genres != null && tags != null) {
            Anilist.genres = genres
            Anilist.tags = tags
            true
        } else false
    }

    suspend fun getGenres(genres: ArrayList<String>, listener: ((Pair<String, String>) -> Unit)) {
        genres.forEach {
            getGenreThumbnail(it).apply {
                if (this != null) {
                    listener.invoke(it to this.thumbnail)
                }
            }
        }
    }

    private suspend fun getGenreThumbnail(genre: String): Genre? {
        val genres = loadData<MutableMap<String, Genre>>("genre_thumb") ?: mutableMapOf()
        if (genres.checkGenreTime(genre)) {
            try {
                val genreQuery =
                    """{ Page(perPage: 10){media(genre:"$genre", sort: TRENDING_DESC, type: ANIME, countryOfOrigin:"JP") {id bannerImage title{english romaji userPreferred} } } }"""
                executeQuery<Query.Page>(genreQuery, force = true, cache = AnilistCache.ONE_WEEK)?.data?.page?.media?.forEach {
                    if (genres.checkId(it.id) && it.bannerImage != null) {
                        genres[genre] = Genre(
                            genre,
                            it.id,
                            it.bannerImage!!,
                            System.currentTimeMillis()
                        )
                        saveData("genre_thumb", genres)
                        return genres[genre]
                    }
                }
            } catch (e: Exception) {
                logError(e)
            }
        } else {
            return genres[genre]
        }
        return null
    }

    suspend fun search(
        type: String,
        page: Int? = null,
        perPage: Int? = null,
        search: String? = null,
        sort: String? = null,
        genres: MutableList<String>? = null,
        tags: MutableList<String>? = null,
        format: String? = null,
        isAdult: Boolean = false,
        onList: Boolean? = null,
        excludedGenres: MutableList<String>? = null,
        excludedTags: MutableList<String>? = null,
        seasonYear: Int? = null,
        season: String? = null,
        id: Int? = null,
        hd: Boolean = false,
        cache: Int? = AnilistCache.FIVE_MINUTES,
    ): SearchResults? {
        val query = """
query (${"$"}page: Int = 1, ${"$"}id: Int, ${"$"}type: MediaType, ${"$"}isAdult: Boolean = false, ${"$"}search: String, ${"$"}format: [MediaFormat], ${"$"}status: MediaStatus, ${"$"}countryOfOrigin: CountryCode, ${"$"}source: MediaSource, ${"$"}season: MediaSeason, ${"$"}seasonYear: Int, ${"$"}year: String, ${"$"}onList: Boolean, ${"$"}yearLesser: FuzzyDateInt, ${"$"}yearGreater: FuzzyDateInt, ${"$"}episodeLesser: Int, ${"$"}episodeGreater: Int, ${"$"}durationLesser: Int, ${"$"}durationGreater: Int, ${"$"}chapterLesser: Int, ${"$"}chapterGreater: Int, ${"$"}volumeLesser: Int, ${"$"}volumeGreater: Int, ${"$"}licensedBy: [String], ${"$"}isLicensed: Boolean, ${"$"}genres: [String], ${"$"}excludedGenres: [String], ${"$"}tags: [String], ${"$"}excludedTags: [String], ${"$"}minimumTagRank: Int, ${"$"}sort: [MediaSort] = [POPULARITY_DESC, SCORE_DESC]) {
  Page(page: ${"$"}page, perPage: ${perPage ?: 50}) {
    pageInfo {
      total
      perPage
      currentPage
      lastPage
      hasNextPage
    }
    media(id: ${"$"}id, type: ${"$"}type, season: ${"$"}season, format_in: ${"$"}format, status: ${"$"}status, countryOfOrigin: ${"$"}countryOfOrigin, source: ${"$"}source, search: ${"$"}search, onList: ${"$"}onList, seasonYear: ${"$"}seasonYear, startDate_like: ${"$"}year, startDate_lesser: ${"$"}yearLesser, startDate_greater: ${"$"}yearGreater, episodes_lesser: ${"$"}episodeLesser, episodes_greater: ${"$"}episodeGreater, duration_lesser: ${"$"}durationLesser, duration_greater: ${"$"}durationGreater, chapters_lesser: ${"$"}chapterLesser, chapters_greater: ${"$"}chapterGreater, volumes_lesser: ${"$"}volumeLesser, volumes_greater: ${"$"}volumeGreater, licensedBy_in: ${"$"}licensedBy, isLicensed: ${"$"}isLicensed, genre_in: ${"$"}genres, genre_not_in: ${"$"}excludedGenres, tag_in: ${"$"}tags, tag_not_in: ${"$"}excludedTags, minimumTagRank: ${"$"}minimumTagRank, sort: ${"$"}sort, isAdult: ${"$"}isAdult) {
      id
      idMal
      isAdult
      status
      chapters
      episodes
      nextAiringEpisode {
        episode
      }
      type
      genres
      meanScore
      isFavourite
      format
      bannerImage
      coverImage {
        large
        extraLarge
      }
      title {
        english
        romaji
        userPreferred
      }
      mediaListEntry {
        progress
        private
        score(format: POINT_100)
        status
      }
    }
  }
}
        """.replace("\n", " ").replace("""  """, "")
        val variables = """{"type":"$type","isAdult":$isAdult
            ${if (onList != null) ""","onList":$onList""" else ""}
            ${if (page != null) ""","page":"$page"""" else ""}
            ${if (id != null) ""","id":"$id"""" else ""}
            ${if (seasonYear != null) ""","seasonYear":"$seasonYear"""" else ""}
            ${if (season != null) ""","season":"$season"""" else ""}
            ${if (search != null) ""","search":"$search"""" else ""}
            ${if (sort != null) ""","sort":"$sort"""" else ""}
            ${if (format != null) ""","format":"${format.replace(" ", "_")}"""" else ""}
            ${if (genres?.isNotEmpty() == true) ""","genres":[${genres.joinToString { "\"$it\"" }}]""" else ""}
            ${
            if (excludedGenres?.isNotEmpty() == true)
                ""","excludedGenres":[${
                    excludedGenres.joinToString {
                        "\"${
                            it.replace(
                                "Not ",
                                ""
                            )
                        }\""
                    }
                }]"""
            else ""
        }
            ${if (tags?.isNotEmpty() == true) ""","tags":[${tags.joinToString { "\"$it\"" }}]""" else ""}
            ${
            if (excludedTags?.isNotEmpty() == true)
                ""","excludedTags":[${
                    excludedTags.joinToString {
                        "\"${
                            it.replace(
                                "Not ",
                                ""
                            )
                        }\""
                    }
                }]"""
            else ""
        }
            }""".replace("\n", " ").replace("""  """, "")

        val response =
            executeQuery<Query.Page>(query, variables, force = true,
                cache = if (!search.isNullOrBlank() && cache != null) AnilistCache.FIVE_MINUTES else cache,
                listDependent = onList != null)?.data?.page
        if (response?.media != null) {
            val responseArray = arrayListOf<Media>()
            response.media?.forEach { i ->
                val userStatus = i.mediaListEntry?.status.toString()
                val genresArr = arrayListOf<String>()
                if (i.genres != null) {
                    i.genres?.forEach { genre ->
                        genresArr.add(genre)
                    }
                }
                val media = Media(i)
                if (!hd) media.cover = i.coverImage?.large
                media.relation = if (onList == true) userStatus else null
                media.genres = genresArr
                responseArray.add(media)
            }

            val pageInfo = response.pageInfo ?: return null

            return SearchResults(
                type = type,
                perPage = perPage,
                search = search,
                sort = sort,
                isAdult = isAdult,
                onList = onList,
                genres = genres,
                excludedGenres = excludedGenres,
                tags = tags,
                excludedTags = excludedTags,
                format = format,
                seasonYear = seasonYear,
                season = season,
                results = responseArray,
                page = pageInfo.currentPage.toString().toIntOrNull() ?: 0,
                hasNextPage = pageInfo.hasNextPage == true,
            )
        } else {

            snackString(
                Anilist.lastErrorMessage
                    ?: currContext()?.getString(R.string.empty_response)
            )
        }
        return null
    }

    private suspend fun airingPage(page: Int, greater: Long, lesser: Long, cache: Int): Page? {
        val query = """{
Page(page:$page,perPage:50) {
    pageInfo {
        hasNextPage
        total
    }
    airingSchedules(
        airingAt_greater: $greater
        airingAt_lesser: $lesser
        sort:TIME_DESC
    ) {
        episode
        airingAt
        media {
            id
            idMal
            status
            chapters
            episodes
            nextAiringEpisode { episode }
            isAdult
            type
            meanScore
            isFavourite
            format
            bannerImage
            countryOfOrigin
            coverImage { large }
            title {
                english
                romaji
                userPreferred
            }
            mediaListEntry {
                progress
                private
                score(format: POINT_100)
                status
            }
        }
    }
}
        }""".replace("\n", " ").replace("""  """, "")
        return executeQuery<Query.Page>(query, force = true, cache = cache)?.data?.page
    }

    internal data class RecentAnime(val titles: MutableList<Media>, val nextUpdateMs: Long)

    // Keep the GraphQL bounds fixed while
    // the local cutoff moves, so successive episode releases reuse the same pages.
    internal suspend fun recentlyUpdated(): RecentAnime? {
        val releaseDelay = 30 * 60L
        val window = AnilistCache.SIX_HOURS * 60L
        val lookback = 72 * 60 * 60L
        val now = System.currentTimeMillis() / 1000
        val cutoff = now - releaseDelay
        val start = cutoff / window * window
        val end = start + window
        val listOnly = loadData<Boolean>("recently_list_only") ?: false
        val titles = mutableListOf<Media>()
        val seen = mutableSetOf<Int>()
        var nextUpdate = end + releaseDelay
        var page = 1
        do {
            val result = airingPage(page, start - lookback, end, AnilistCache.SIX_HOURS)
                ?: return if (page == 1) null else RecentAnime(titles, (now + 300) * 1000)
            val schedules = result.airingSchedules ?: return null
            for (schedule in schedules) {
                val aired = schedule.airingAt?.toLong() ?: continue
                val media = schedule.media ?: continue
                if (listOnly) {
                    if (media.mediaListEntry == null) continue
                } else if (media.countryOfOrigin != "JP" || (!Anilist.adult && media.isAdult != false)) continue
                if (aired > cutoff) {
                    nextUpdate = minOf(nextUpdate, aired + releaseDelay)
                    continue
                }
                if (aired < cutoff - lookback || !seen.add(media.id)) continue
                titles.add(Media(media).apply {
                    schedule.episode?.let { anime?.nextAiringEpisode = it }
                })
                nextUpdate = minOf(nextUpdate, aired + releaseDelay + lookback + 1)
                if (titles.size == 50) break
            }
            page++
            // Only request older pages when the first batch leaves a sparse carousel.
        } while (titles.size < 20 && schedules.isNotEmpty() && result.pageInfo?.hasNextPage == true)
        Log.d("AniListGraphQL", "RECENT titles=" + titles.size + " pages=" + (page - 1) +
            " next local check in " + (nextUpdate - now) + "s")
        return RecentAnime(titles, nextUpdate * 1000)
    }

    suspend fun airingCalendar(greater: Long, lesser: Long): MutableList<Media> {
        val list = mutableListOf<Media>()
        var page = 1
        do {
            val result = airingPage(page++, greater / 300 * 300, lesser / 300 * 300, AnilistCache.FIVE_MINUTES) ?: break
            val schedules = result.airingSchedules?.takeIf { it.isNotEmpty() } ?: break
            for (schedule in schedules) {
                val media = schedule.media ?: continue
                if (media.countryOfOrigin != "JP" || (!Anilist.adult && media.isAdult != false)) continue
                val episode = schedule.episode ?: continue
                val aired = schedule.airingAt ?: continue
                list.add(Media(media).apply { relation = "$episode,$aired" })
            }
        } while (result.pageInfo?.hasNextPage == true)
        list.reverse()
        return list
    }

    suspend fun getCharacterDetails(character: Character): Character {
        val query = """ {
  Character(id: ${character.id}) {
    id
    age
    gender
    description
    dateOfBirth {
      year
      month
      day
    }
    media(page: 0,sort:[POPULARITY_DESC,SCORE_DESC]) {
      pageInfo {
        total
        perPage
        currentPage
        lastPage
        hasNextPage
      }
      edges {
        id
        characterRole
        node {
          id
          idMal
          isAdult
          status
          chapters
          episodes
          nextAiringEpisode { episode }
          type
          meanScore
          isFavourite
          format
          bannerImage
          countryOfOrigin
          coverImage { large }
          title {
              english
              romaji
              userPreferred
          }
          mediaListEntry {
              progress
              private
              score(format: POINT_100)
              status
          }
        }
      }
    }
  }
}""".replace("\n", " ").replace("""  """, "")
        executeQuery<Query.Character>(
            query,
            force = true,
            cache = AnilistCache.ONE_WEEK
        )?.data?.character?.apply {
            character.age = age
            character.gender = gender
            character.description = description
            character.dateOfBirth = dateOfBirth
            character.roles = arrayListOf()
            media?.edges?.forEach { i ->
                val m = Media(i)
                m.relation = i.characterRole.toString()
                character.roles?.add(m)
            }
        }
        return character
    }

    suspend fun getStudioDetails(studio: Studio): Studio {
        fun query(page: Int = 0) = """ {
  Studio(id: ${studio.id}) {
    id
    media(page: $page,sort:START_DATE_DESC) {
      pageInfo{
        hasNextPage
      }
      edges {
        id
        node {
          id
          idMal
          isAdult
          status
          chapters
          episodes
          nextAiringEpisode { episode }
          type
          meanScore
          startDate{ year }
          isFavourite
          format
          bannerImage
          countryOfOrigin
          coverImage { large }
          title {
              english
              romaji
              userPreferred
          }
          mediaListEntry {
              progress
              private
              score(format: POINT_100)
              status
          }
        }
      }
    }
  }
}""".replace("\n", " ").replace("""  """, "")

        var hasNextPage = true
        val yearMedia = mutableMapOf<String, ArrayList<Media>>()
        var page = 0
        while (hasNextPage) {
            page++
            hasNextPage =
                executeQuery<Query.Studio>(
                    query(page),
                    force = true,
                    cache = AnilistCache.ONE_WEEK
                )?.data?.studio?.media?.let {
                    it.edges?.forEach { i ->
                        i.node?.apply {
                            val status = status.toString()
                            val year = startDate?.year?.toString() ?: "TBA"
                            val title = if (status != "CANCELLED") year else status
                            if (!yearMedia.containsKey(title))
                                yearMedia[title] = arrayListOf()
                            yearMedia[title]?.add(Media(this))
                        }
                    }
                    it.pageInfo?.hasNextPage == true
                } ?: false
        }
        if (yearMedia.contains("CANCELLED")) {
            val a = yearMedia["CANCELLED"]!!
            yearMedia.remove("CANCELLED")
            yearMedia["CANCELLED"] = a
        }
        studio.yearMedia = yearMedia
        return studio
    }

    suspend fun getAuthorDetails(author: Author): Author {
        fun query(page: Int = 0) = """ {
  Staff(id: ${author.id}) {
    id
    staffMedia(page: $page,sort:START_DATE_DESC) {
      pageInfo{
        hasNextPage
      }
      edges {
        staffRole
        id
        node {
          id
          idMal
          isAdult
          status
          chapters
          episodes
          nextAiringEpisode { episode }
          type
          meanScore
          startDate{ year }
          isFavourite
          format
          bannerImage
          countryOfOrigin
          coverImage { large }
          title {
              english
              romaji
              userPreferred
          }
          mediaListEntry {
              progress
              private
              score(format: POINT_100)
              status
          }
        }
      }
    }
  }
}""".replace("\n", " ").replace("""  """, "")

        var hasNextPage = true
        val yearMedia = mutableMapOf<String, ArrayList<Media>>()
        var page = 0

        while (hasNextPage) {
            page++
            hasNextPage =
                executeQuery<Query.Author>(
                    query(page),
                    force = true,
                    cache = AnilistCache.ONE_WEEK
                )?.data?.author?.staffMedia?.let {
                    it.edges?.forEach { i ->
                        i.node?.apply {
                            val status = status.toString()
                            val year = startDate?.year?.toString() ?: "TBA"
                            val title = if (status != "CANCELLED") year else status
                            if (!yearMedia.containsKey(title))
                                yearMedia[title] = arrayListOf()
                            val media = Media(this)
                            media.relation = i.staffRole
                            yearMedia[title]?.add(media)
                        }
                    }
                    it.pageInfo?.hasNextPage == true
                } ?: false
        }

        if (yearMedia.contains("CANCELLED")) {
            val a = yearMedia["CANCELLED"]!!
            yearMedia.remove("CANCELLED")
            yearMedia["CANCELLED"] = a
        }
        author.yearMedia = yearMedia
        return author
    }

    suspend fun fetchAiringSchedule(userId: Int): List<AiringScheduleEntity> {
        val query = """
query (${'$'}userId: Int) {
  MediaListCollection(userId: ${'$'}userId, type: ANIME, status_in: [CURRENT, REPEATING, PLANNING]) {
    lists {
      entries {
        media {
          id
          status
          title {
            userPreferred
            english
            romaji
          }
          nextAiringEpisode {
            episode
            airingAt
          }
        }
      }
    }
  }
}
""".trimIndent()

        val variables = "{\"userId\": $userId}"

        val response = Anilist.executeQuery<Query.MediaListCollection>(
            query = query,
            variables = variables,
            cache = AnilistCache.FIVE_MINUTES
        ) ?: return emptyList()

        val nowSeconds = System.currentTimeMillis() / 1000
        val byMediaId = linkedMapOf<Int, AiringScheduleEntity>()

        response.data?.mediaListCollection?.lists?.forEach { listGroup ->
            listGroup.entries?.forEach { entry ->
                val media = entry.media ?: return@forEach
                val nextAiring = media.nextAiringEpisode ?: return@forEach

                val episode = nextAiring.episode ?: 0
                val airingAt = nextAiring.airingAt?.toLong() ?: 0L
                if (airingAt <= 0L || episode <= 0) return@forEach

                val statusName = media.status?.toString()
                val isFinishedOrCancelled = statusName.equals("FINISHED", ignoreCase = true) ||
                        statusName.equals("CANCELLED", ignoreCase = true)
                if (isFinishedOrCancelled && airingAt <= nowSeconds) return@forEach

                val title = media.title?.userPreferred?.takeIf { it.isNotBlank() }
                    ?: media.title?.english?.takeIf { it.isNotBlank() }
                    ?: media.title?.romaji?.takeIf { it.isNotBlank() }
                    ?: "Unknown"

                byMediaId[media.id] = AiringScheduleEntity(
                    mediaId = media.id,
                    title = title,
                    episodeNumber = episode,
                    airingAt = airingAt
                )
            }
        }

        return byMediaId.values.toList()
    }
}
