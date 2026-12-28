package ani.saikou.connections.anilist.room

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface AnilistCacheDao {

    @Query("SELECT * FROM anilist_query_cache WHERE cacheKey = :key LIMIT 1")
    suspend fun get(key: String): AnilistCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entry: AnilistCacheEntity)

    @Query("DELETE FROM anilist_query_cache WHERE expiresAt < :now")
    suspend fun deleteExpired(now: Long = System.currentTimeMillis())

    @Query("DELETE FROM anilist_query_cache WHERE cacheKey IN " +
        "(SELECT cacheKey FROM anilist_query_cache WHERE expiresAt != :persistentExpiry ORDER BY createdAt DESC LIMIT -1 OFFSET :limit)")
    suspend fun trim(limit: Int, persistentExpiry: Long)

    // Lists can gain a new entry. Detail and browse results only need eviction
    // when they contain the edited media. A list-entry deletion may lack a media ID.
    @Query("""
        DELETE FROM anilist_query_cache
        WHERE cacheKey GLOB :account || ':*'
          AND cacheKey NOT GLOB :account || ':static:*'
          AND (:mediaId IS NULL OR cacheKey GLOB :account || ':lists:*'
            OR cacheKey GLOB :account || ':media-' || :mediaId || ':*'
            OR (cacheKey NOT GLOB :account || ':metadata-' || :mediaId || ':*'
                AND (rawJson GLOB '*"id":' || :mediaId || '[^0-9]*'
                  OR rawJson GLOB '*"id": ' || :mediaId || '[^0-9]*')))
    """)
    suspend fun invalidate(account: String, mediaId: Int?)

    @Query("DELETE FROM anilist_query_cache")
    suspend fun clearAll()
}