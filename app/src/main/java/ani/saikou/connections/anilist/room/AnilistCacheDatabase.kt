package ani.saikou.connections.anilist.room

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import ani.saikou.connections.anilist.room.debrid.DebridAccountDao
import ani.saikou.connections.anilist.room.debrid.DebridAccountEntity
import ani.saikou.connections.anilist.room.subscriptions.AiringScheduleDao
import ani.saikou.connections.anilist.room.subscriptions.AiringScheduleEntity
import ani.saikou.connections.anilist.room.subscriptions.MangaSubscriptionDao
import ani.saikou.connections.anilist.room.subscriptions.MangaSubscriptionEntity

@Database(
    entities = [
        AnilistCacheEntity::class,
        AiringScheduleEntity::class,
        MangaSubscriptionEntity::class,
        DebridAccountEntity::class,
    ],
    version = 5,
    exportSchema = false
)
abstract class AnilistCacheDatabase : RoomDatabase() {

    abstract fun cacheDao(): AnilistCacheDao
    abstract fun airingScheduleDao(): AiringScheduleDao
    abstract fun debridAccountDao(): DebridAccountDao

    abstract fun mangaSubscriptionDao(): MangaSubscriptionDao

    companion object {
        @Volatile
        private var INSTANCE: AnilistCacheDatabase? = null

        fun getInstance(context: Context): AnilistCacheDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AnilistCacheDatabase::class.java,
                    "anilist_cache.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = false)
                    .build().also { INSTANCE = it }
            }
        }
    }
}