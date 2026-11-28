package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.Album
import com.example.data.model.VaultMedia
import com.example.data.repository.VaultRepository
import com.example.ui.viewmodel.VaultViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VaultLogicTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: VaultRepository
    private lateinit var viewModel: VaultViewModel

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = VaultRepository(context, database.vaultDao())
        viewModel = VaultViewModel(repository)
    }

    @After
    fun teardown() {
        database.close()
    }

    @Test
    fun testPbkdf2SaltedPinHashing() {
        val pin = "1234"
        val salt = "a1b2c3d4e5f60708"
        val hash1 = viewModel.hashPIN(pin, salt)
        val hash2 = viewModel.hashPIN(pin, salt)

        assertEquals("PBKDF2 hash should be deterministic for same salt", hash1, hash2)
        assertTrue("PBKDF2 hash length should be 64 characters (256 bits)", hash1.length == 64)
    }

    @Test
    fun testLegacySha256FallbackHash() {
        val pin = "1234"
        val legacyHash = viewModel.hashPINLegacy(pin)
        assertTrue("Legacy hash should produce 64 character hex string", legacyHash.length == 64)
    }

    @Test
    fun testOptimizedRoomFavoriteToggleAndGetMediaById() {
        runBlocking {
            val mediaId = UUID.randomUUID().toString()
            val media = VaultMedia(
                id = mediaId,
                name = "Test_Photo",
                type = "photo",
                mime = "image/jpeg",
                timestamp = System.currentTimeMillis(),
                date = "08 Aug 2026",
                isFavorite = false,
                size = 1024L
            )
            database.vaultDao().insertMedia(media)

            val retrieved = repository.getMediaById(mediaId)
            assertNotNull("Retrieved media should not be null", retrieved)
            assertEquals("Test_Photo", retrieved?.name)
            assertFalse(retrieved!!.isFavorite)

            repository.toggleFavorite(mediaId)
            val updated = repository.getMediaById(mediaId)
            assertTrue("Media should now be favorite", updated!!.isFavorite)
        }
    }

    @Test
    fun testOptimizedAlbumDeletionUntagsMediaAtomically() {
        runBlocking {
            val albumId = UUID.randomUUID().toString()
            val album = Album(id = albumId, name = "Private Folder")
            database.vaultDao().insertAlbum(album)

            val mediaId = UUID.randomUUID().toString()
            val media = VaultMedia(
                id = mediaId,
                name = "Document",
                type = "photo",
                mime = "image/jpeg",
                timestamp = System.currentTimeMillis(),
                date = "08 Aug 2026",
                isFavorite = false,
                size = 2048L,
                albumId = albumId
            )
            database.vaultDao().insertMedia(media)

            // Delete album via repository
            repository.deleteAlbum(albumId)

            val retrievedMedia = repository.getMediaById(mediaId)
            assertNotNull(retrievedMedia)
            assertEquals("Media should be untagged from deleted album", null, retrievedMedia?.albumId)

            val albums = database.vaultDao().getAllAlbumsList()
            assertTrue("Album list should be empty after deletion", albums.isEmpty())
        }
    }

    @Test
    fun testBackupExportAndSinglePassRestoreIntegration() {
        runBlocking {
            val albumId = UUID.randomUUID().toString()
            repository.createAlbum("Holiday")

            val backupFile = File(context.cacheDir, "test_backup.vault")
            var progressReported = false

            val exportSuccess = repository.exportBackup(backupFile) { progress, message ->
                if (progress > 0f) progressReported = true
            }

            assertTrue("Backup export should succeed", exportSuccess)
            assertTrue("Backup file must exist", backupFile.exists())
            assertTrue("Backup file size must be > 0", backupFile.length() > 0)

            // Test restoring from the created backup file
            var restoreProgressReported = false
            val restoreSuccess = repository.importBackup(backupFile) { progress, message ->
                if (progress > 0f) restoreProgressReported = true
            }

            assertTrue("Backup restore should succeed", restoreSuccess is com.example.data.repository.BackupImportResult.Success)
            backupFile.delete()
        }
    }

    @Test
    fun testAutoLockSettingPersistenceAndSync() {
        runBlocking {
            // Initially default is true
            assertTrue("Default auto lock should be true", viewModel.isAutoLockEnabled.value)

            // Turn off auto lock
            viewModel.setAutoLockEnabled(false)
            assertFalse("Auto lock should now be false", viewModel.isAutoLockEnabled.value)

            // Re-instantiate ViewModel to verify synchronous persistence via SharedPreferences
            val newViewModel = VaultViewModel(repository)
            assertFalse("New ViewModel should immediately read false from prefs", newViewModel.isAutoLockEnabled.value)
        }
    }

    @Test
    fun crackManifestVerifier() {
        val saltHex = "493381fa7241779702983bbcbe739350"
        val ivHex = "09ba58c4931796887f03a896f1acac11"
        val verifierHex = "0208256d3c391927ac057508b5687d71b3e2551de7eca5093e841bd841226985"
        val expected = "KAMUS_VAULT_PROTECTED_2026"

        val saltBytes = com.example.util.CryptoUtils.hexToBytes(saltHex)
        val ivBytes = com.example.util.CryptoUtils.hexToBytes(ivHex)
        val verifierBytesTarget = com.example.util.CryptoUtils.hexToBytes(verifierHex)

        val candidates = listOf(
            "kamus", "kamus2026", "Kamus2026", "KAMUS2026", "Kamus", "KAMUS",
            "abadi", "adab", "afeksi", "anitya", "asmaraloka", "arunika", "atma",
            "amerta", "agrapana", "aksara", "alun", "anala", "bahtera", "baskara",
            "cakrawala", "cendekia", "derana", "harmoni", "gemintang", "lentera",
            "mahakarya", "persada", "saujana", "renjana", "swastamita", "samudra",
            "nirwana", "1234", "2026", "vault", "Vault", "VAULT", "kunci",
            "rahasia", "password", "admin", "123456", "0000", "1111", "7777",
            "8888", "9999", "kamusvault", "kamus_vault", "KAMUS_VAULT_PROTECTED_2026",
            "12345", "12345678", "password123", "secret", "secret123", "2024", "2025"
        )

        var foundPassword: String? = null
        for (pwd in candidates) {
            try {
                val secretKey = com.example.util.CryptoUtils.deriveBackupKey(pwd, saltBytes)
                val decrypted = com.example.util.CryptoUtils.decryptBytes(verifierBytesTarget, secretKey, ivBytes)
                val decStr = String(decrypted, Charsets.UTF_8)
                System.out.println("Tried password '$pwd' -> decrypted: '$decStr'")
                if (decStr == expected) {
                    foundPassword = pwd
                    System.out.println("FOUND PASSWORD: $pwd")
                    break
                }
            } catch (e: Exception) {
                // ignore decryption failures
            }
        }

        System.out.println("CRACK RESULT PASSWORD: $foundPassword")
        assertNotNull("Password should be found", foundPassword)
    }
}
