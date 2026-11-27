package ani.saikou.connections.anilist.room.subscriptions

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface MangaSubscriptionDao {

    @Query("SELECT * FROM manga_subscriptions")
    suspend fun getAll(): List<MangaSubscriptionEntity>

    @Query("SELECT * FROM manga_subscriptions WHERE mediaId = :mediaId LIMIT 1")
    suspend fun getByMediaId(mediaId: Int): MangaSubscriptionEntity?

    @Query("SELECT * FROM manga_subscriptions WHERE pendingNotification = 1")
    suspend fun getReadyToNotify(): List<MangaSubscriptionEntity>

    @Upsert
    suspend fun upsert(row: MangaSubscriptionEntity)

    @Query("DELETE FROM manga_subscriptions WHERE mediaId NOT IN (:ids)")
    suspend fun pruneNotIn(ids: List<Int>)

    @Query("DELETE FROM manga_subscriptions WHERE mediaId = :mediaId")
    suspend fun deleteByMediaId(mediaId: Int)

    @Query(
        """
        UPDATE manga_subscriptions
        SET pendingNotification = 0, lastNotifiedAt = :now
        WHERE mediaId = :mediaId
        """
    )
    suspend fun markNotified(mediaId: Int, now: Long = System.currentTimeMillis())
}