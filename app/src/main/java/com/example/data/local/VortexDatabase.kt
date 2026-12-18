package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PlaylistEntity::class,
        ChannelEntity::class,
        EpgProgramEntity::class,
        WatchHistoryEntity::class,
        AddonEntity::class,
        VodWatchProgressEntity::class,
        PhoneAccountEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class VortexDatabase : RoomDatabase() {
    abstract fun playlistDao(): PlaylistDao
    abstract fun channelDao(): ChannelDao
    abstract fun epgDao(): EpgDao
    abstract fun watchHistoryDao(): WatchHistoryDao
    abstract fun addonDao(): AddonDao
    abstract fun vodWatchProgressDao(): VodWatchProgressDao
    abstract fun phoneAccountDao(): PhoneAccountDao

    companion object {
        @Volatile
        private var INSTANCE: VortexDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `addons` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `addonId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `version` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `logoUrl` TEXT NOT NULL,
                        `sourceType` TEXT NOT NULL,
                        `encryptedManifestUrl` TEXT NOT NULL,
                        `maskedManifestUrl` TEXT NOT NULL,
                        `baseUrl` TEXT NOT NULL,
                        `typesJson` TEXT NOT NULL,
                        `resourcesJson` TEXT NOT NULL,
                        `catalogsJson` TEXT NOT NULL,
                        `isEnabled` INTEGER NOT NULL DEFAULT 1,
                        `installedAtMillis` INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_channels_name` ON `channels` (`name`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_channels_isFeatured` ON `channels` (`isFeatured`)")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vod_watch_progress` (
                        `mediaKey` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `mediaType` TEXT NOT NULL,
                        `posterUrl` TEXT NOT NULL,
                        `backgroundUrl` TEXT NOT NULL,
                        `releaseInfo` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `addonDbId` INTEGER NOT NULL,
                        `addonMediaId` TEXT NOT NULL,
                        `addonName` TEXT NOT NULL,
                        `m3uChannelId` INTEGER NOT NULL,
                        `episodeId` TEXT NOT NULL,
                        `episodeSeason` INTEGER NOT NULL,
                        `episodeNumber` INTEGER NOT NULL,
                        `episodeTitle` TEXT NOT NULL,
                        `lastStreamUrl` TEXT NOT NULL,
                        `lastSourceBadge` TEXT NOT NULL,
                        `positionMs` INTEGER NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`mediaKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_vod_watch_progress_updatedAtMillis` ON `vod_watch_progress` (`updatedAtMillis`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `phone_accounts` (
                        `phoneE164` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `pinSalt` TEXT NOT NULL,
                        `pinHash` TEXT NOT NULL,
                        `encryptedVaultJson` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`phoneE164`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_phone_accounts_updatedAtMillis` ON `phone_accounts` (`updatedAtMillis`)")
            }
        }

        fun getInstance(context: Context): VortexDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    VortexDatabase::class.java,
                    "vortextv_db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

