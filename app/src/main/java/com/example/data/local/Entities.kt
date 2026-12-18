package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sourceType: String,
    val maskedSource: String,
    val encryptedSource: String,
    val encryptedUsername: String = "",
    val encryptedPassword: String = "",
    val encryptedCustomHeaders: String = "",
    val epgUrl: String? = null,
    val channelCount: Int = 0,
    val lastUpdatedMillis: Long = System.currentTimeMillis(),
    val isActive: Boolean = true
)

@Entity(
    tableName = "channels",
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["playlistId"]),
        Index(value = ["category"]),
        Index(value = ["isFavorite"]),
        Index(value = ["tvgId"]),
        Index(value = ["name"]),
        Index(value = ["isFeatured"])
    ]
)
data class ChannelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val name: String,
    val tvgId: String,
    val tvgName: String,
    val logoUrl: String,
    val rawGroupTitle: String,
    val category: String,
    val maskedStreamUrl: String,
    val encryptedStreamUrl: String,
    val encryptedHeaders: String = "",
    val language: String = "",
    val country: String = "",
    val isFavorite: Boolean = false,
    val isFeatured: Boolean = false,
    val sortOrder: Int = 0
)

@Entity(
    tableName = "epg_programs",
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["playlistId"]),
        Index(value = ["channelEpgId", "startTimeMillis", "endTimeMillis"])
    ]
)
data class EpgProgramEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val channelEpgId: String,
    val title: String,
    val description: String,
    val category: String,
    val startTimeMillis: Long,
    val endTimeMillis: Long
)

@Entity(
    tableName = "watch_history",
    foreignKeys = [
        ForeignKey(
            entity = ChannelEntity::class,
            parentColumns = ["id"],
            childColumns = ["channelId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["watchedAtMillis"])]
)
data class WatchHistoryEntity(
    @PrimaryKey val channelId: Long,
    val playlistId: Long,
    val watchedAtMillis: Long,
    val lastPositionMillis: Long = 0L
)

@Entity(tableName = "addons")
data class AddonEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val addonId: String,
    val name: String,
    val version: String,
    val description: String,
    val logoUrl: String,
    val sourceType: String, // "STREMIO" or "NUVIO"
    val encryptedManifestUrl: String,
    val maskedManifestUrl: String,
    val baseUrl: String,
    val typesJson: String,
    val resourcesJson: String,
    val catalogsJson: String,
    val isEnabled: Boolean = true,
    val installedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "vod_watch_progress",
    indices = [Index(value = ["updatedAtMillis"])]
)
data class VodWatchProgressEntity(
    @PrimaryKey val mediaKey: String,
    val title: String,
    val mediaType: String, // "movie" or "series"
    val posterUrl: String = "",
    val backgroundUrl: String = "",
    val releaseInfo: String = "",
    val description: String = "",
    val addonDbId: Long = -1L,
    val addonMediaId: String = "",
    val addonName: String = "",
    val m3uChannelId: Long = 0L,
    val episodeId: String = "",
    val episodeSeason: Int = 0,
    val episodeNumber: Int = 0,
    val episodeTitle: String = "",
    val lastStreamUrl: String = "",
    val lastSourceBadge: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "phone_accounts",
    indices = [Index(value = ["updatedAtMillis"])]
)
data class PhoneAccountEntity(
    @PrimaryKey val phoneE164: String,
    val displayName: String,
    val pinSalt: String,
    val pinHash: String,
    val encryptedVaultJson: String,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

