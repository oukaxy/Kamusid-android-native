package com.example.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.example.data.model.Album
import com.example.data.model.Setting
import com.example.data.model.VaultMedia

@Database(entities = [Album::class, VaultMedia::class, Setting::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun vaultDao(): VaultDao
}
