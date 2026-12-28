package ani.saikou.connections.anilist

import android.content.ActivityNotFoundException
import android.content.Context
import android.util.Log
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri
import ani.saikou.Mapper
import ani.saikou.R
import ani.saikou.client
import ani.saikou.connections.anilist.room.AnilistCache
import ani.saikou.currContext
import ani.saikou.logError
import ani.saikou.openLinkInBrowser
import ani.saikou.snackString
import java.io.File
import java.util.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

object Anilist {
    val query: AnilistQueries = AnilistQueries()
    val mutation: AnilistMutations = AnilistMutations()

    var token: String? = null
    var username: String? = null
    var adult: Boolean = false
    var userid: Int? = null
    var avatar: String? = null
    var bg: String? = null
    var episodesWatched: Int? = null
    var chapterRead: Int? = null

    var genres: ArrayList<String>? = null
    var tags: Map<Boolean, List<String>>? = null

    var lastErrorMessage: String? = null

    private val tokenMutex = Mutex()
    private var isTokenChecked = false



    val sortBy = listOf(
        "SCORE_DESC", "POPULARITY_DESC", "TRENDING_DESC",
        "TITLE_ENGLISH", "TITLE_ENGLISH_DESC", "SCORE"
    )

    val seasons = listOf("WINTER", "SPRING", "SUMMER", "FALL")

    val anime_formats = listOf(
        "TV", "TV SHORT", "MOVIE", "SPECIAL", "OVA", "ONA", "MUSIC"
    )

    val manga_formats = listOf("MANGA", "NOVEL", "ONE SHOT")

    val authorRoles = listOf("Original Creator", "Story & Art", "Story")

    private val cal: Calendar = Calendar.getInstance()
    private val currentYear = cal.get(Calendar.YEAR)
    private val currentSeason: Int = when (cal.get(Calendar.MONTH)) {
        0, 1, 2   -> 0
        3, 4, 5   -> 1
        6, 7, 8   -> 2
        9, 10, 11 -> 3
        else      -> 0
    }

    private fun getSeason(next: Boolean): Pair<String, Int> {
        var newSeason = if (next) currentSeason + 1 else currentSeason - 1
        var newYear = currentYear
        if (newSeason > 3) {
            newSeason = 0
            newYear++
        } else if (newSeason < 0) {
            newSeason = 3
            newYear--
        }
        return seasons[newSeason] to newYear
    }

    val currentSeasons = listOf(
        getSeason(false),
        seasons[currentSeason] to currentYear,
        getSeason(true)
    )

    fun loginIntent(context: Context) {
        val clientID = 6818
        try {
            CustomTabsIntent.Builder().build().launchUrl(
                context,
                "https://anilist.co/api/v2/oauth/authorize?client_id=$clientID&response_type=token".toUri()
            )
        } catch (e: ActivityNotFoundException) {
            openLinkInBrowser("https://anilist.co/api/v2/oauth/authorize?client_id=$clientID&response_type=token")
        }
    }

    suspend fun ensureToken(context: Context? = currContext()): String? {
        if (isTokenChecked && token != null) return token
        return tokenMutex.withLock {
            if (!isTokenChecked) {
                context?.let { ctx ->
                    if ("anilistToken" in ctx.fileList()) {
                        token = File(ctx.filesDir, "anilistToken").readText().trim()
                    }
                }
                isTokenChecked = true
            }
            token
        }
    }

    fun getSavedToken(context: Context): Boolean {
        if ("anilistToken" in context.fileList()) {
            token = File(context.filesDir, "anilistToken").readText().trim()
            isTokenChecked = true
            return true
        }
        isTokenChecked = true
        return false
    }

    private val cacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun removeSavedToken(context: Context) {
        token = null
        username = null
        adult = false
        userid = null
        avatar = null
        bg = null
        episodesWatched = null
        chapterRead = null
        isTokenChecked = false
        cacheScope.launch { AnilistCache.clear() }
        if ("anilistToken" in context.fileList()) {
            File(context.filesDir, "anilistToken").delete()
        }
    }

    @Serializable
    data class GraphQlErrorResponse(
        val data: String? = null,
        val errors: List<GraphQlError>? = null
    )

    @Serializable
    data class GraphQlError(
        val message: String? = null,
        val status: Int? = null
    )

    fun snackForStatus(status: Int?, fallbackMessage: String?): String {
        val ctx = currContext()
        return when (status) {
            429 -> ctx?.getString(R.string.anilist_rate_limited)
                ?: "Too many requests. Please wait a moment and try again."

            403 -> {
                fallbackMessage?.takeIf { it.isNotBlank() }
                    ?: ctx?.getString(R.string.anilist_temporarily_disabled)
                    ?: "AniList is temporarily unavailable. Check their Discord for status."
            }

            400 -> "400 Bad Request"
            401 -> "401 Unauthorized"
            404 -> "404 Not Found"
            405 -> "405 Method Not Allowed"
            408 -> "408 Request Timeout"
            409 -> "409 Conflict"
            500 -> "500 Internal Server Error"
            502 -> "502 Bad Gateway"
            503 -> "503 Service Unavailable"
            504 -> "504 Gateway Timeout"

            else -> {
                fallbackMessage?.takeIf { it.isNotBlank() }
                    ?: if (status != null) "HTTP Error $status" else "Unknown Error"
            }
        }
    }

    fun captureGraphQlErrors(text: String): Boolean {
        if (!text.contains("\"errors\"")) return false

        val parsed = try {
            Mapper.parse<GraphQlErrorResponse>(text)
        } catch (e: Throwable) {
            logError(e, post = false)
            null
        }

        val errs = parsed?.errors.orEmpty()
        if (errs.isEmpty()) {
            lastErrorMessage = currContext()?.getString(R.string.error_getting_data)
                ?: "Error getting Data from AniList."
            return true
        }

        val first = errs[0]
        lastErrorMessage = snackForStatus(first.status, first.message)

        if (errs.size > 1) {
            val extra = errs.drop(1).joinToString("\n") { e ->
                e.message?.takeIf { it.isNotBlank() } ?: "Unknown error"
            }
            lastErrorMessage = "$lastErrorMessage\n$extra"
        }

        return true
    }

    private const val LOG_TAG = "AniListGraphQL"
    private val requestNumber = java.util.concurrent.atomic.AtomicLong()

    fun logSwipe(screen: String) {
        Log.d(LOG_TAG, "SWIPE $screen checking cache, no entries invalidated")
    }

    private val readSlots = kotlinx.coroutines.sync.Semaphore(3)
    private val retryAt = java.util.concurrent.atomic.AtomicLong()

    /** Cache times are in minutes. Explicit null requests a live read. Writes always bypass Room. */
    suspend inline fun <reified T : Any> executeQuery(
        query: String,
        variables: String = "",
        force: Boolean = false,
        useToken: Boolean = true,
        cache: Int? = AnilistCache.FIVE_MINUTES,
        mediaId: Int? = null,
        listDependent: Boolean = false
    ): T? = execute(query, variables, force, useToken, cache, mediaId, listDependent) { Mapper.parse<T>(it) }

    @PublishedApi
    internal suspend fun <T : Any> execute(
        query: String, variables: String, force: Boolean, useToken: Boolean,
        cache: Int?, mediaId: Int?, listDependent: Boolean, decode: (String) -> T
    ): T? = withContext(Dispatchers.IO) {
        lastErrorMessage = null
        val mutation = query.trimStart().startsWith("mutation")
        val operation = when {
            mutation -> "Mutation"
            "MediaListCollection" in query -> "MediaListCollection"
            "favourites" in query -> "Favourites"
            "Viewer" in query -> "Viewer"
            "airingSchedules" in query -> "AiringSchedule"
            "staffPreview:" in query -> "Metadata"
            "Page(" in query -> "Page"
            "Media(" in query -> "Media"
            else -> "Query"
        }
        val trace = "#" + requestNumber.incrementAndGet() + " $operation"
        val session = ensureToken()
        if (session == null && !force) {
            Log.d(LOG_TAG, "$trace SKIP no session")
            return@withContext null
        }
        val auth = session.takeIf { useToken }
        try {
            if (mutation) {
                val raw = request(trace, query, variables, auth, true) ?: return@withContext null
                AnilistCache.invalidate(auth, mediaId)
                return@withContext decode(raw)
            }
            if (cache == null || cache <= 0) {
                return@withContext readSlots.withPermit { request(trace, query, variables, auth, false) }?.let(decode)
            }
            val bucket = when {
                mediaId != null && "staffPreview:" in query -> "metadata-$mediaId"
                mediaId != null -> "media-$mediaId"
                listDependent || "MediaListCollection" in query || "favourites" in query || "Viewer" in query -> "lists"
                "Page(" in query -> "feed"
                "mediaListEntry" in query || "isFavourite" in query -> "browse"
                else -> "static"
            }
            var parsed: T? = null
            val raw = AnilistCache.read(query, variables, auth, cache, bucket, trace) {
                readSlots.withPermit { request(trace, query, variables, auth, false) }?.also {
                    // Validate before persisting. Other callers decode their own mutable models.
                    parsed = decode(it)
                }
            } ?: return@withContext null
            if (useToken && token != session) return@withContext null
            parsed ?: decode(raw)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(LOG_TAG, "$trace FAILED " + e.javaClass.simpleName)
            null
        }
    }

    private suspend fun request(trace: String, query: String, variables: String, auth: String?, mutation: Boolean): String? {
        if (!mutation && android.os.SystemClock.elapsedRealtime() < retryAt.get()) {
            lastErrorMessage = snackForStatus(429, null)
            Log.d(LOG_TAG, "$trace SKIP rate limit cooldown")
            throw java.io.IOException("AniList cooldown")
        }
        val headers = mutableMapOf("Content-Type" to "application/json", "Accept" to "application/json")
        if (auth != null) headers["Authorization"] = "Bearer $auth"
        val started = android.os.SystemClock.elapsedRealtime()
        Log.d(LOG_TAG, "$trace POST")
        val response = client.post("https://graphql.anilist.co/", headers,
            data = mapOf("query" to query, "variables" to variables))
        val status = response.code
        val elapsed = android.os.SystemClock.elapsedRealtime() - started
        val remaining = response.headers["X-RateLimit-Remaining"] ?: "unknown"
        Log.d(LOG_TAG, "$trace HTTP $status in $elapsed ms remaining=$remaining")
        if (status == 429) {
            val seconds = response.headers["Retry-After"]?.toLongOrNull()?.coerceIn(1, 3600) ?: 60L
            val until = android.os.SystemClock.elapsedRealtime() + seconds * 1000L
            retryAt.updateAndGet { maxOf(it, until) }
            Log.d(LOG_TAG, "$trace COOLDOWN $seconds seconds")
        }
        val raw = response.text
        if (status == 429 || status in 500..599) {
            lastErrorMessage = snackForStatus(status, null)
            throw java.io.IOException("AniList HTTP $status")
        }
        if (captureGraphQlErrors(raw)) {
            Log.d(LOG_TAG, "$trace GraphQL error")
            return null
        }
        if (raw.trim() == "{\"data\":null}") return null
        if (status !in 200..299 || !raw.trimStart().startsWith("{")) {
            lastErrorMessage = snackForStatus(status, null)
            return null
        }
        return raw
    }
}
