package ani.saikou.connections.anilist.room.subscriptions

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "manga_subscriptions")
data class MangaSubscriptionEntity(
    @PrimaryKey val mediaId: Int,
    val title: String,
    val saveName: String,
    val knownChapterLinksJson: String = "[]",
    val highestChapter: Float = 0f,
    val latestChapterNumber: String = "",
    val latestChapterLink: String = "",
    val pendingNotification: Boolean = false,
    val lastCheckedAt: Long = 0L,
    val lastNotifiedAt: Long = 0L,
)