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
        AddonEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class VortexDatabase : RoomDatabase() {
    abstract fun playlistDao(): PlaylistDao
    abstract fun channelDao(): ChannelDao
    abstract fun epgDao(): EpgDao
    abstract fun watchHistoryDao(): WatchHistoryDao
    abstract fun addonDao(): AddonDao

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

        fun getInstance(context: Context): VortexDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    VortexDatabase::class.java,
                    "vortextv_db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
