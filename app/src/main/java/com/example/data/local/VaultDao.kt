package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.data.model.Album
import com.example.data.model.Setting
import com.example.data.model.VaultMedia
import kotlinx.coroutines.flow.Flow

@Dao
interface VaultDao {
    // Albums
    @Query("SELECT * FROM albums ORDER BY createdAt DESC")
    fun getAllAlbums(): Flow<List<Album>>

    @Query("SELECT * FROM albums ORDER BY createdAt DESC")
    suspend fun getAllAlbumsList(): List<Album>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAlbum(album: Album)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAlbumList(albums: List<Album>)

    @Query("DELETE FROM albums WHERE id = :id")
    suspend fun deleteAlbumById(id: String)

    @Query("DELETE FROM albums")
    suspend fun clearAllAlbums()

    // Media
    @Query("SELECT * FROM vault_media ORDER BY timestamp DESC")
    fun getAllMedia(): Flow<List<VaultMedia>>

    @Query("SELECT * FROM vault_media ORDER BY timestamp DESC")
    suspend fun getAllMediaList(): List<VaultMedia>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMedia(media: VaultMedia)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMediaList(mediaList: List<VaultMedia>)

    @Update
    suspend fun updateMedia(media: VaultMedia)

    @Query("SELECT * FROM vault_media WHERE id = :id")
    suspend fun getMediaById(id: String): VaultMedia?

    @Query("UPDATE vault_media SET isFavorite = CASE WHEN isFavorite = 1 THEN 0 ELSE 1 END WHERE id = :id")
    suspend fun toggleFavoriteById(id: String)

    @Query("UPDATE vault_media SET hasThumbnail = :hasThumbnail WHERE id = :id")
    suspend fun updateMediaThumbnail(id: String, hasThumbnail: Boolean)

    @Transaction
    @Query("UPDATE vault_media SET hasThumbnail = :hasThumbnail WHERE id IN (:ids)")
    suspend fun updateMediaThumbnailsBatch(ids: List<String>, hasThumbnail: Boolean)

    @Query("UPDATE vault_media SET albumId = NULL WHERE albumId = :albumId")
    suspend fun clearAlbumIdFromMedia(albumId: String)

    @Transaction
    suspend fun deleteAlbumAndUntagMedia(albumId: String) {
        clearAlbumIdFromMedia(albumId)
        deleteAlbumById(albumId)
    }

    @Query("DELETE FROM vault_media WHERE id = :id")
    suspend fun deleteMediaById(id: String)

    @Query("DELETE FROM vault_media WHERE albumId = :albumId")
    suspend fun deleteMediaByAlbumId(albumId: String)

    @Query("DELETE FROM vault_media")
    suspend fun clearAllMedia()

    @Transaction
    @Query("UPDATE vault_media SET albumId = :albumId WHERE id IN (:ids)")
    suspend fun updateMediaAlbum(ids: List<String>, albumId: String?)

    // Settings
    @Query("SELECT * FROM settings WHERE `key` = :key")
    suspend fun getSetting(key: String): Setting?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSetting(setting: Setting)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSettingList(settings: List<Setting>)

    @Query("DELETE FROM settings WHERE `key` = :key")
    suspend fun deleteSetting(key: String)

    @Query("DELETE FROM settings")
    suspend fun clearAllSettings()

    // Atomic Restore Transaction - Fast bulk upsert that overlays data without wiping existing uncorrupted items
    @Transaction
    suspend fun restoreDatabaseTransaction(
        albums: List<Album>,
        mediaList: List<VaultMedia>,
        currentPinHash: String?,
        currentSalt: String?
    ) {
        insertAlbumList(albums)
        insertMediaList(mediaList)
        if (currentPinHash != null) {
            insertSetting(Setting("pin", currentPinHash))
        }
        if (currentSalt != null) {
            insertSetting(Setting("pin_salt", currentSalt))
        }
    }
}
