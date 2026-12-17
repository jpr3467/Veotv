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

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY isActive DESC, lastUpdatedMillis DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun getPlaylistById(id: Long): PlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Update
    suspend fun updatePlaylist(playlist: PlaylistEntity)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylistById(id: Long)

    @Query("UPDATE playlists SET isActive = :active WHERE id = :id")
    suspend fun setPlaylistActive(id: Long, active: Boolean)
}

@Dao
interface ChannelDao {
    @Query(
        """
        SELECT c.* FROM channels c
        INNER JOIN playlists p ON c.playlistId = p.id
        WHERE p.isActive = 1
        ORDER BY c.sortOrder ASC
        """
    )
    fun observeActiveChannels(): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE isFavorite = 1 ORDER BY name ASC")
    fun observeFavoriteChannels(): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE id = :id")
    suspend fun getChannelById(id: Long): ChannelEntity?

    @Query("SELECT * FROM channels WHERE playlistId = :playlistId")
    suspend fun getChannelsByPlaylist(playlistId: Long): List<ChannelEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChannels(channels: List<ChannelEntity>)

    @Query("DELETE FROM channels WHERE playlistId = :playlistId")
    suspend fun deleteChannelsByPlaylist(playlistId: Long)

    @Query("UPDATE channels SET isFavorite = :favorite WHERE id = :channelId")
    suspend fun setFavorite(channelId: Long, favorite: Boolean)

    @Transaction
    suspend fun replaceChannelsForPlaylist(playlistId: Long, newChannels: List<ChannelEntity>) {
        val existingFavorites = getChannelsByPlaylist(playlistId)
            .filter { it.isFavorite }
            .map { it.name.lowercase() }
            .toSet()

        deleteChannelsByPlaylist(playlistId)
        val merged = newChannels.map { channel ->
            if (existingFavorites.contains(channel.name.lowercase())) {
                channel.copy(isFavorite = true)
            } else {
                channel
            }
        }
        insertChannels(merged)
    }
}

@Dao
interface EpgDao {
    @Query("SELECT * FROM epg_programs WHERE endTimeMillis >= :fromMillis AND startTimeMillis <= :toMillis ORDER BY startTimeMillis ASC")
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
