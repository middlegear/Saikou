package ani.saikou.connections.anilist.room

import android.content.Context
import android.util.Base64
import android.util.Log
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.ByteString.Companion.encodeUtf8

/** Persistent responses and in-flight reads are isolated by authorization context. */
object AnilistCache {
    const val UNTIL_EDIT = Int.MAX_VALUE
    const val FIVE_MINUTES = 5
    const val SIX_HOURS = 6 * 60
    const val TWENTY_FOUR_HOURS = 24 * 60
    const val ONE_WEEK = 7 * 24 * 60
    private const val STALE_MS = 24 * 60 * 60_000L
    private const val MAX_ROWS = 300
    private const val MAX_ROW_BYTES = 1_500_000
    private const val GZIP_PREFIX = "gzip:"

    @Volatile private var dao: AnilistCacheDao? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writes = Mutex()
    private val pending = mutableMapOf<String, Deferred<String?>>()
    @Volatile private var generation = 0L
    private var nextTrim = 0L

    fun init(context: Context) {
        dao = AnilistCacheDatabase.getInstance(context).cacheDao()
    }

    private fun account(token: String?) = token?.encodeUtf8()?.sha256()?.hex() ?: "public"

    private suspend fun <T> database(block: suspend (AnilistCacheDao) -> T): T? {
        val storage = dao ?: return null
        return try {
            block(storage)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("AnilistCache", "Cache unavailable: " + e.javaClass.simpleName)
            null
        }
    }

    // An older read must not repopulate a response after a list edit or logout.
    suspend fun invalidate(token: String?, mediaId: Int?) = writes.withLock {
        generation++
        database { it.invalidate(account(token), mediaId) }
    }

    suspend fun clear() = writes.withLock {
        generation++
        database { it.clearAll() }
    }

    // Only lists can be compressed: other buckets use JSON IDs for targeted eviction.
    private fun encode(raw: String, persistent: Boolean): String? {
        val bytes = raw.toByteArray()
        if (bytes.size <= MAX_ROW_BYTES) return raw
        if (!persistent) return null
        val buffer = ByteArrayOutputStream()
        GZIPOutputStream(buffer).use { it.write(bytes) }
        val packed = GZIP_PREFIX + Base64.encodeToString(buffer.toByteArray(), Base64.NO_WRAP)
        return packed.takeIf { it.length <= MAX_ROW_BYTES }
    }

    private fun unpack(raw: String): String {
        if (!raw.startsWith(GZIP_PREFIX)) return raw
        val bytes = Base64.decode(raw.removePrefix(GZIP_PREFIX), Base64.NO_WRAP)
        return GZIPInputStream(bytes.inputStream()).bufferedReader().use { it.readText() }
    }

    suspend fun read(
        query: String, variables: String, token: String?, ttl: Int,
        bucket: String, trace: String, fetch: suspend () -> String?
    ): String? {
        val hash = (query + '\u0000' + variables).encodeUtf8().sha256().hex()
        val key = account(token) + ":" + bucket + ":" + hash
        val version = generation
        val requestId = "$version:$ttl:$key"
        val task = synchronized(pending) {
            pending[requestId]?.also { Log.d("AniListGraphQL", "$trace JOIN in-flight request") } ?: scope.async(start = CoroutineStart.LAZY) {
                val entry = database { storage ->
                    storage.get(key)?.let { it.copy(rawJson = unpack(it.rawJson)) }
                }
                val now = System.currentTimeMillis()
                val persistent = ttl == UNTIL_EDIT
                if (entry != null && now < entry.expiresAt && (persistent || now < entry.createdAt + ttl * 60_000L)) {
                    Log.d("AniListGraphQL", "$trace ROOM HIT")
                    return@async entry.rawJson
                }
                Log.d("AniListGraphQL", "$trace ROOM " + if (entry == null) "MISS" else "EXPIRED")
                val stale = entry?.takeIf { now - it.expiresAt <= STALE_MS }?.rawJson
                val raw = try { fetch() } catch (e: java.io.IOException) {
                    if (stale == null) throw e
                    Log.d("AniListGraphQL", "$trace ROOM STALE fallback")
                    return@async stale
                } ?: return@async null
                // A fallback never renews its own expiry. Avoid oversized CursorWindow rows.
                encode(raw, persistent && bucket == "lists")?.let { payload ->
                    writes.withLock {
                        if (version == generation) database { storage ->
                            val created = System.currentTimeMillis()
                            val expiry = if (persistent) Long.MAX_VALUE else created + ttl * 60_000L
                            storage.put(AnilistCacheEntity(key, payload, expiry, created))
                            Log.d("AniListGraphQL", "$trace ROOM STORE " + if (persistent) "until edit" else "$ttl min")
                            if (created >= nextTrim) {
                                storage.deleteExpired(created - STALE_MS)
                                storage.trim(MAX_ROWS, Long.MAX_VALUE)
                                nextTrim = created + 15 * 60_000L
                            }
                        }
                    }
                }
                raw
            }.also { created ->
                pending[requestId] = created
                created.invokeOnCompletion { synchronized(pending) { pending.remove(requestId) } }
            }
        }
        return task.await()
    }
}
