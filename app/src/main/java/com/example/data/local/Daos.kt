package com.example.data.local

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class WatchHistoryJoined(
    @Embedded val history: WatchHistoryEntity,
    @Relation(
        parentColumn = "channelId",
        entityColumn = "id"
    )
    val channel: ChannelEntity?
)

data class CategoryCountTuple(
    val category: String,
    val total: Int
)

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY isActive DESC, lastUpdatedMillis DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists ORDER BY lastUpdatedMillis DESC")
    suspend fun getAllPlaylistsOnce(): List<PlaylistEntity>

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun getPlaylistById(id: Long): PlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Update
    suspend fun updatePlaylist(playlist: PlaylistEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertPlaylistBlocking(playlist: PlaylistEntity): Long

    @Update
    fun updatePlaylistBlocking(playlist: PlaylistEntity)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylistById(id: Long)

    @Query("UPDATE playlists SET isActive = :active WHERE id = :id")
    suspend fun setPlaylistActive(id: Long, active: Boolean)
}

@Dao
interface ChannelDao {
    @Query(
        """
        SELECT COUNT(*) FROM channels c
        INNER JOIN playlists p ON c.playlistId = p.id
        WHERE p.isActive = 1
        """
    )
    fun observeActiveChannelCount(): Flow<Int>

    @Query(
        """
        SELECT c.category AS category, COUNT(*) AS total FROM channels c
        INNER JOIN playlists p ON c.playlistId = p.id
        WHERE p.isActive = 1
        GROUP BY c.category
        """
    )
    fun observeCategoryCounts(): Flow<List<CategoryCountTuple>>

    @Query(
        """
        SELECT c.* FROM channels c
        INNER JOIN playlists p ON c.playlistId = p.id
        WHERE p.isActive = 1 AND c.isFeatured = 1
        ORDER BY c.sortOrder ASC
        LIMIT :limit
        """
    )
    fun observeFeaturedChannels(limit: Int = 20): Flow<List<ChannelEntity>>

    @Query(
        """
        SELECT c.* FROM channels c
        INNER JOIN playlists p ON c.playlistId = p.id
        WHERE p.isActive = 1
          AND (:category IS NULL OR c.category = :category)
        ORDER BY c.sortOrder ASC
        LIMIT :limit
        """
    )
    fun observeChannelsByCategoryPaged(category: String?, limit: Int): Flow<List<ChannelEntity>>

    @Query(
        """
        SELECT COUNT(*) FROM channels c
        INNER JOIN playlists p ON c.playlistId = p.id
        WHERE p.isActive = 1
          AND (
            c.category = 'PELICULAS'
            OR c.maskedStreamUrl LIKE '%/movie/%'
            OR (
              (c.maskedStreamUrl LIKE '%.mp4%' OR c.maskedStreamUrl LIKE '%.mkv%' OR c.maskedStreamUrl LIKE '%.avi%' OR c.maskedStreamUrl LIKE '%.mov%')
              AND c.category != 'SERIES'
              AND c.maskedStreamUrl NOT LIKE '%/series/%'
            )
          )
        """
    )
    fun observeVodMoviesCount(): Flow<Int>

    @Query(
        """
        SELECT COUNT(*) FROM channels c
        INNER JOIN playlists p ON c.playlistId = p.id
        WHERE p.isActive = 1
          AND (c.category = 'SERIES' OR c.maskedStreamUrl LIKE '%/series/%')
        """
    )
    fun observeVodSeriesCount(): Flow<Int>

    @Query(
        """
        SELECT c.* FROM channels c
        INNER JOIN playlists p ON c.playlistId = p.id
        WHERE p.isActive = 1
          AND (
            c.category IN ('PELICULAS', 'SERIES')
            OR c.maskedStreamUrl LIKE '%/movie/%'
            OR c.maskedStreamUrl LIKE '%/series/%'
            OR c.maskedStreamUrl LIKE '%.mp4%'
            OR c.maskedStreamUrl LIKE '%.mkv%'
            OR c.maskedStreamUrl LIKE '%.avi%'
            OR c.maskedStreamUrl LIKE '%.mov%'
          )
          AND (
            :subCategory IS NULL
            OR (:subCategory = 'SERIES' AND (c.category = 'SERIES' OR c.maskedStreamUrl LIKE '%/series/%'))
            OR (:subCategory = 'PELICULAS' AND c.category != 'SERIES' AND c.maskedStreamUrl NOT LIKE '%/series/%')
          )
          AND (:query = '' OR c.name LIKE '%' || :query || '%' OR c.rawGroupTitle LIKE '%' || :query || '%')
        ORDER BY c.sortOrder ASC
        LIMIT :limit
        """
    )
    fun observeMoviesAndSeriesPaged(subCategory: String?, query: String, limit: Int): Flow<List<ChannelEntity>>

    @Query(
        """
        SELECT c.* FROM channels c
        INNER JOIN playlists p ON c.playlistId = p.id
        WHERE p.isActive = 1
          AND (
            c.category = 'MUSICA'
            OR c.rawGroupTitle LIKE '%music%'
            OR c.rawGroupTitle LIKE '%músic%'
            OR c.rawGroupTitle LIKE '%concierto%'
            OR c.rawGroupTitle LIKE '%karaoke%'
            OR c.name LIKE '%concierto%'
            OR c.name LIKE '%musical%'
          )
        ORDER BY c.sortOrder ASC
        LIMIT :limit
        """
    )
    fun observeMusicAndConcertChannels(limit: Int = 25): Flow<List<ChannelEntity>>

    @Query(
        """
        SELECT c.* FROM channels c
        INNER JOIN playlists p ON c.playlistId = p.id
        WHERE p.isActive = 1
          AND :query != ''
          AND (c.name LIKE '%' || :query || '%' OR c.rawGroupTitle LIKE '%' || :query || '%')
          AND c.category NOT IN ('PELICULAS', 'SERIES')
          AND c.maskedStreamUrl NOT LIKE '%/movie/%'
          AND c.maskedStreamUrl NOT LIKE '%/series/%'
          AND c.maskedStreamUrl NOT LIKE '%.mp4%'
          AND c.maskedStreamUrl NOT LIKE '%.mkv%'
          AND c.maskedStreamUrl NOT LIKE '%.avi%'
        ORDER BY c.sortOrder ASC
        LIMIT :limit
        """
    )
    fun observeLiveChannelsMatchingQuery(query: String, limit: Int = 30): Flow<List<ChannelEntity>>

    @Query(
        """
        SELECT c.* FROM channels c
        INNER JOIN playlists p ON c.playlistId = p.id
        WHERE p.isActive = 1
          AND (
            :query = ''
            OR c.name LIKE '%' || :query || '%'
            OR c.rawGroupTitle LIKE '%' || :query || '%'
            OR c.category LIKE '%' || :query || '%'
          )
        ORDER BY c.sortOrder ASC
        LIMIT :limit
        """
    )
    fun searchActiveChannelsPaged(query: String, limit: Int): Flow<List<ChannelEntity>>

    @Query(
        """
        SELECT c.* FROM channels c
        INNER JOIN playlists p ON c.playlistId = p.id
        WHERE p.isActive = 1
        ORDER BY c.sortOrder ASC
        LIMIT :limit
        """
    )
    fun observeQuickSwitcherChannels(limit: Int = 80): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE isFavorite = 1 ORDER BY name ASC")
    fun observeFavoriteChannels(): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE id = :id")
    suspend fun getChannelById(id: Long): ChannelEntity?

    @Query("SELECT * FROM channels WHERE playlistId = :playlistId")
    suspend fun getChannelsByPlaylist(playlistId: Long): List<ChannelEntity>

    @Query("SELECT LOWER(name) FROM channels WHERE playlistId = :playlistId AND isFavorite = 1")
    fun getFavoriteChannelNamesByPlaylistBlocking(playlistId: Long): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChannels(channels: List<ChannelEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertChannelsBlocking(channels: List<ChannelEntity>)

    @Query("DELETE FROM channels WHERE playlistId = :playlistId")
    suspend fun deleteChannelsByPlaylist(playlistId: Long)

    @Query("DELETE FROM channels WHERE playlistId = :playlistId")
    fun deleteChannelsByPlaylistBlocking(playlistId: Long)

    @Query("UPDATE channels SET isFavorite = :favorite WHERE id = :channelId")
    suspend fun setFavorite(channelId: Long, favorite: Boolean)

    @Transaction
    suspend fun replaceChannelsForPlaylist(playlistId: Long, newChannels: List<ChannelEntity>) {
        val existingFavorites = getFavoriteChannelNamesByPlaylistBlocking(playlistId).toHashSet()
        deleteChannelsByPlaylistBlocking(playlistId)
        val merged = if (existingFavorites.isEmpty()) {
            newChannels
        } else {
            newChannels.map { channel ->
                if (existingFavorites.contains(channel.name.lowercase())) {
                    channel.copy(isFavorite = true)
                } else {
                    channel
                }
            }
        }
        merged.chunked(2000).forEach { batch ->
            insertChannelsBlocking(batch)
        }
    }
}

@Dao
interface EpgDao {
    @Query("SELECT * FROM epg_programs WHERE endTimeMillis >= :fromMillis AND startTimeMillis <= :toMillis ORDER BY startTimeMillis ASC LIMIT 3000")
    fun observeProgramsInWindow(fromMillis: Long, toMillis: Long): Flow<List<EpgProgramEntity>>

    @Query("SELECT * FROM epg_programs WHERE channelEpgId = :channelEpgId AND endTimeMillis >= :nowMillis ORDER BY startTimeMillis ASC LIMIT 10")
    suspend fun getUpcomingForChannel(channelEpgId: String, nowMillis: Long): List<EpgProgramEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPrograms(programs: List<EpgProgramEntity>)

    @Query("DELETE FROM epg_programs WHERE playlistId = :playlistId")
    suspend fun deleteProgramsByPlaylist(playlistId: Long)

    @Transaction
    suspend fun replaceProgramsForPlaylist(playlistId: Long, programs: List<EpgProgramEntity>) {
        deleteProgramsByPlaylist(playlistId)
        programs.chunked(500).forEach { batch ->
            insertPrograms(batch)
        }
    }
}

@Dao
interface WatchHistoryDao {
    @Transaction
    @Query("SELECT * FROM watch_history ORDER BY watchedAtMillis DESC LIMIT 60")
    fun observeWatchHistory(): Flow<List<WatchHistoryJoined>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistory(item: WatchHistoryEntity)

    @Query("DELETE FROM watch_history")
    suspend fun clearHistory()
}

@Dao
interface AddonDao {
    @Query("SELECT * FROM addons ORDER BY installedAtMillis DESC")
    fun observeAddons(): Flow<List<AddonEntity>>

    @Query("SELECT * FROM addons ORDER BY installedAtMillis DESC")
    suspend fun getAllAddonsOnce(): List<AddonEntity>

    @Query("SELECT * FROM addons WHERE isEnabled = 1 ORDER BY installedAtMillis DESC")
    suspend fun getEnabledAddons(): List<AddonEntity>

    @Query("SELECT * FROM addons WHERE id = :id")
    suspend fun getAddonById(id: Long): AddonEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAddon(addon: AddonEntity): Long

    @Query("UPDATE addons SET isEnabled = :enabled WHERE id = :id")
    suspend fun setAddonEnabled(id: Long, enabled: Boolean)

    @Query("DELETE FROM addons WHERE id = :id")
    suspend fun deleteAddonById(id: Long)
}

@Dao
interface VodWatchProgressDao {
    @Query("SELECT * FROM vod_watch_progress ORDER BY updatedAtMillis DESC LIMIT 60")
    fun observeAllProgress(): Flow<List<VodWatchProgressEntity>>

    @Query("SELECT * FROM vod_watch_progress ORDER BY updatedAtMillis DESC LIMIT 60")
    suspend fun getAllProgressOnce(): List<VodWatchProgressEntity>

    @Query("SELECT * FROM vod_watch_progress WHERE mediaKey = :mediaKey LIMIT 1")
    suspend fun getByMediaKey(mediaKey: String): VodWatchProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProgress(item: VodWatchProgressEntity)

    @Query("DELETE FROM vod_watch_progress WHERE mediaKey = :mediaKey")
    suspend fun deleteByMediaKey(mediaKey: String)

    @Query("DELETE FROM vod_watch_progress")
    suspend fun clearAll()
}

@Dao
interface PhoneAccountDao {
    @Query("SELECT * FROM phone_accounts WHERE phoneE164 = :phoneE164 LIMIT 1")
    suspend fun getAccount(phoneE164: String): PhoneAccountEntity?

    @Query("SELECT * FROM phone_accounts WHERE phoneE164 = :phoneE164 LIMIT 1")
    fun observeAccount(phoneE164: String): Flow<PhoneAccountEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAccount(account: PhoneAccountEntity)

    @Query("UPDATE phone_accounts SET encryptedVaultJson = :vaultJson, updatedAtMillis = :updatedAtMillis WHERE phoneE164 = :phoneE164")
    suspend fun updateVault(phoneE164: String, vaultJson: String, updatedAtMillis: Long)
}

