package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "vault_media")
data class VaultMedia(
    @PrimaryKey val id: String, // UUID
    val name: String,
    val type: String, // "photo", "video", "gif"
    val mime: String,
    val timestamp: Long,
    val date: String,
    val isFavorite: Boolean = false,
    val size: Long, // bytes
    val albumId: String? = null, // associated album id
    val hasThumbnail: Boolean = false
)
