package ani.saikou.subcriptions.manga

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ani.saikou.R
import ani.saikou.connections.anilist.Anilist
import ani.saikou.connections.anilist.room.AnilistCacheDatabase
import ani.saikou.connections.anilist.room.subscriptions.MangaSubscriptionEntity
import ani.saikou.loadData
import ani.saikou.parsers.loadShowResponseJson
import ani.saikou.logError
import ani.saikou.media.Media
import ani.saikou.parsers.HMangaSources
import ani.saikou.parsers.MangaChapter
import ani.saikou.parsers.MangaParser
import ani.saikou.saveData
import ani.saikou.subcriptions.Notifications
import ani.saikou.subcriptions.Subscription
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import kotlin.math.abs
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds

object MangaSubscriptionManager {

    private const val MANGA_CHANNEL_ID = "manga_notifications"
    private const val MANGA_CHANNEL_NAME = "New Chapters"
    private const val MANGA_NOTIF_ID_OFFSET = 100_000
    private const val MANGA_REFRESH_FLOOR_MINUTES = 360L
    private const val PER_SOURCE_DELAY_MIN_MS = 1_500L
    private const val PER_SOURCE_DELAY_MAX_MS = 3_000L
    private const val LAST_MANGA_REFRESH_KEY = "manga_subscriptions_last_refreshed"

    private fun dao(context: Context) =
        AnilistCacheDatabase.getInstance(context).mangaSubscriptionDao()

    private fun canPostNotifications(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context, Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED

    private fun ensureMangaChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(MANGA_CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                MANGA_CHANNEL_ID,
                MANGA_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                enableVibration(true)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun decodeLinks(json: String): Set<String> {
        if (json.isBlank()) return emptySet()
        return try {
            val arr = JSONArray(json)
            buildSet(arr.length()) {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i, "")
                    if (v.isNotEmpty()) add(v)
                }
            }
        } catch (_: Exception) {
            emptySet()
        }
    }

    private fun encodeLinks(links: Collection<String>): String {
        val arr = JSONArray()
        links.distinct().forEach { arr.put(it) }
        return arr.toString()
    }

    private fun extractUserProgressChapter(media: Media): Float =
        (media.userProgress ?: 0).toFloat()

    private fun mediaTitleOf(media: Media, fallback: String = ""): String =
        media.userPreferredName.ifBlank {
            media.nameRomaji.ifBlank { fallback }
        }

    private fun isFinishedAndMatched(media: Media, extensionChapterCountOrMax: Float): Boolean {
        val statusName = media.status?.toString()
        if (!statusName.equals("FINISHED", ignoreCase = true)) return false
        val anilistTotal = media.manga?.totalChapters ?: return false
        if (anilistTotal <= 0) return false
        return abs(extensionChapterCountOrMax - anilistTotal.toFloat()) < 0.01f ||
                extensionChapterCountOrMax >= anilistTotal.toFloat()
    }

    private suspend fun resolveOrAutoBindParser(
        context: Context,
        media: Media
    ): Pair<MangaParser, List<MangaChapter>>? {
        val candidates = HMangaSources.list.mapNotNull { it.get.value as? MangaParser }
            .filter { parser -> !parser.isNSFW || media.isAdult }

        for (parser in candidates) {
            if (parser.saveName.isBlank()) continue
            val saved = loadShowResponseJson("${parser.saveName}_${media.id}", context)
            if (saved != null && saved.link.isNotBlank()) {
                val chapters = parser.loadChapters(saved.link, saved.extra)
                return parser to chapters
            }
        }

        for (parser in candidates) {
            if (parser.saveName.isBlank() || parser.hostUrl.isBlank()) continue
            val found = try {
                parser.autoSearch(media)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                logError(t)
                null
            }
            if (found != null && found.link.isNotBlank()) {
                val chapters = parser.loadChapters(found.link, found.extra)
                return parser to chapters
            }
        }

        return null
    }

    private suspend fun seedInitialSubscription(
        context: Context,
        media: Media,
        parser: MangaParser,
        initialChapters: List<MangaChapter>
    ): MangaSubscriptionEntity {
        val links = initialChapters.map { it.link }.filter { it.isNotBlank() }
        val maxLoadedNum = initialChapters.maxOfOrNull { MangaParserAdapter.parseChapterNumber(it) } ?: 0f
        val progressNum = extractUserProgressChapter(media)
        val highest = maxOf(maxLoadedNum, progressNum)
        val latestCh = initialChapters.maxByOrNull { MangaParserAdapter.parseChapterNumber(it) }

        val entity = MangaSubscriptionEntity(
            mediaId = media.id,
            title = mediaTitleOf(media),
            saveName = parser.saveName,
            knownChapterLinksJson = encodeLinks(links),
            highestChapter = highest,
            latestChapterNumber = latestCh?.number.orEmpty(),
            latestChapterLink = latestCh?.link.orEmpty(),
            pendingNotification = false,
            lastCheckedAt = System.currentTimeMillis(),
            lastNotifiedAt = 0L
        )
        dao(context).upsert(entity)
        return entity
    }

    suspend fun refreshIfStale(
        context: Context,
        force: Boolean = false,
        loadActiveManga: suspend () -> List<Media>
    ) = withContext(Dispatchers.IO) {
        val userIntervalMinutes =
            loadData<Int>("subscriptions_time", context)?.let {
                Subscription.TIME_MINUTES.getOrNull(it)
            } ?: Subscription.TIME_MINUTES[Subscription.DEFAULT_TIME]

        val effectiveFloor = maxOf(userIntervalMinutes, MANGA_REFRESH_FLOOR_MINUTES)
        val lastRefreshedAt = loadData<Long>(LAST_MANGA_REFRESH_KEY, context) ?: 0L
        val nowMillis = System.currentTimeMillis()

        if (!force && nowMillis - lastRefreshedAt < effectiveFloor * 60_000L) {
            return@withContext
        }

        Anilist.getSavedToken(context)
        if (Anilist.token == null) return@withContext
        if (Anilist.userid == null && !Anilist.query.getUserData()) return@withContext

        val trackedList = loadActiveManga()
        val mangaDao = dao(context)
        val existingById = mangaDao.getAll().associateBy { it.mediaId }.toMutableMap()

        val eligibleForSeed = trackedList.filter { media ->
            if (existingById.containsKey(media.id)) return@filter false
            val existingHighest = existingById[media.id]?.highestChapter ?: 0f
            !isFinishedAndMatched(media, existingHighest)
        }

        for (media in eligibleForSeed) {
            try {
                val bound = resolveOrAutoBindParser(context, media) ?: continue
                val maxLoadedNum = bound.second.maxOfOrNull { MangaParserAdapter.parseChapterNumber(it) } ?: 0f
                if (isFinishedAndMatched(media, maxLoadedNum)) {
                    continue
                }
                val seeded = seedInitialSubscription(context, media, bound.first, bound.second)
                existingById[media.id] = seeded
                delay(Random.nextLong(PER_SOURCE_DELAY_MIN_MS, PER_SOURCE_DELAY_MAX_MS + 1).milliseconds)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                logError(t)
            }
        }

        val trackedById = trackedList.associateBy { it.id }
        val keepIds = trackedList.filterNot { media ->
            val knownHighest = existingById[media.id]?.highestChapter ?: 0f
            isFinishedAndMatched(media, knownHighest)
        }.map { it.id }

        if (trackedList.isNotEmpty()) {
            mangaDao.pruneNotIn(keepIds)
        }

        val subscriptions = existingById.values.filter { sub ->
            val media = trackedById[sub.mediaId] ?: return@filter false
            !isFinishedAndMatched(media, sub.highestChapter)
        }

        if (subscriptions.isEmpty()) {
            saveData(LAST_MANGA_REFRESH_KEY, nowMillis, context)
            return@withContext
        }

        coroutineScope {
            subscriptions
                .groupBy { it.saveName }
                .map { (saveName, sourceSubs) ->
                    async(Dispatchers.IO) {
                        for ((index, sub) in sourceSubs.withIndex()) {
                            try {
                                val media = trackedById[sub.mediaId] ?: continue
                                val loaded = MangaParserAdapter.loadChaptersForSubscription(
                                    context = context,
                                    mediaId = sub.mediaId,
                                    saveName = saveName
                                ) ?: continue
                                val chapters = loaded.second

                                if (chapters.isEmpty()) continue

                                val knownLinks = decodeLinks(sub.knownChapterLinksJson)
                                val userProgress = extractUserProgressChapter(media)
                                val baseline = maxOf(userProgress, sub.highestChapter)

                                val newChapters = chapters.filter { ch ->
                                    val chNum = MangaParserAdapter.parseChapterNumber(ch)
                                    ch.link.isNotBlank() && ch.link !in knownLinks && chNum > baseline
                                }

                                val latestNum = chapters.maxOfOrNull { MangaParserAdapter.parseChapterNumber(it) }
                                    ?: sub.highestChapter
                                val newestChapter = newChapters.maxByOrNull { MangaParserAdapter.parseChapterNumber(it) }
                                    ?: chapters.maxByOrNull { MangaParserAdapter.parseChapterNumber(it) }

                                val updatedLinks = knownLinks + chapters.map { it.link }.filter { it.isNotBlank() }
                                val nextHighest = maxOf(latestNum, baseline)
                                val hasNew = sub.pendingNotification || newChapters.isNotEmpty()
                                val checkedAt = System.currentTimeMillis()

                                mangaDao.upsert(
                                    sub.copy(
                                        title = mediaTitleOf(media, sub.title),
                                        knownChapterLinksJson = encodeLinks(updatedLinks),
                                        highestChapter = nextHighest,
                                        latestChapterNumber = newestChapter?.number ?: sub.latestChapterNumber,
                                        latestChapterLink = newestChapter?.link ?: sub.latestChapterLink,
                                        pendingNotification = hasNew,
                                        lastCheckedAt = checkedAt
                                    )
                                )
                            } catch (e: CancellationException) {
                                throw e
                            } catch (t: Throwable) {
                                logError(t)
                            }

                            if (index < sourceSubs.lastIndex) {
                                val delayMs = Random.nextLong(PER_SOURCE_DELAY_MIN_MS, PER_SOURCE_DELAY_MAX_MS + 1)
                                delay(delayMs.milliseconds)
                            }
                        }
                    }
                }.awaitAll()
        }

        saveData(LAST_MANGA_REFRESH_KEY, System.currentTimeMillis(), context)
    }

    @SuppressLint("MissingPermission")
    suspend fun notifyPendingChapters(context: Context) = withContext(Dispatchers.IO) {
        if (!canPostNotifications(context)) return@withContext

        val mangaDao = dao(context)
        val ready = mangaDao.getReadyToNotify()
        if (ready.isEmpty()) return@withContext

        ensureMangaChannel(context)
        val notificationManager = NotificationManagerCompat.from(context)
        val now = System.currentTimeMillis()

        for (entry in ready) {
            val contentText = if (entry.latestChapterNumber.isNotBlank()) {
                "Chapter ${entry.latestChapterNumber} has released!"
            } else {
                "New chapter available!"
            }

            val builder = NotificationCompat.Builder(context, MANGA_CHANNEL_ID)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setSmallIcon(R.drawable.monochrome)
                .setContentTitle(entry.title)
                .setContentText(contentText)
                .setContentIntent(Notifications.getIntent(context, entry.mediaId))
                .setAutoCancel(true)

            val notifId = MANGA_NOTIF_ID_OFFSET + entry.mediaId
            notificationManager.notify(notifId, builder.build())
            mangaDao.markNotified(entry.mediaId, now)
        }
    }
}