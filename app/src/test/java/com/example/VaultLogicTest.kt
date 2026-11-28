package com.example

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.Album
import com.example.data.model.VaultMedia
import com.example.data.repository.BackupImportResult
import com.example.data.repository.VaultRepository
import com.example.ui.viewmodel.VaultViewModel
import com.example.util.ZipChannelReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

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

    @Ignore("Pre-existing manual password-recovery utility test; hardcoded verifier does not match candidate list")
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

    private suspend fun seedMediaItem(
        id: String,
        name: String,
        mediaBytes: ByteArray,
        thumbBytes: ByteArray? = null,
        albumId: String? = null
    ) {
        val mediaDir = File(context.filesDir, "vault_media").apply { mkdirs() }
        val thumbDir = File(context.filesDir, "vault_thumbnails").apply { mkdirs() }
        File(mediaDir, id).writeBytes(mediaBytes)
        if (thumbBytes != null) {
            File(thumbDir, id).writeBytes(thumbBytes)
        }
        database.vaultDao().insertMedia(
            VaultMedia(
                id = id,
                name = name,
                type = "photo",
                mime = "image/jpeg",
                timestamp = 1_700_000_000_000L,
                date = "28 Nov 2026",
                isFavorite = true,
                size = mediaBytes.size.toLong(),
                albumId = albumId,
                hasThumbnail = thumbBytes != null
            )
        )
    }

    private fun externalBackupFile(name: String): File {
        val dir = File(context.filesDir.parentFile, "test_backups").apply { mkdirs() }
        return File(dir, name)
    }

    @Test
    fun testStreamingBackupExportAndRestoreUnencrypted() {
        runBlocking {
            val albumId = UUID.randomUUID().toString()
            database.vaultDao().insertAlbum(Album(id = albumId, name = "Liburan"))
            val mediaId = UUID.randomUUID().toString()
            val mediaBytes = ByteArray(16_384) { (it % 251).toByte() }
            val thumbBytes = ByteArray(2_048) { ((it * 3) % 199).toByte() }
            seedMediaItem(mediaId, "Pantai", mediaBytes, thumbBytes, albumId)

            val backupFile = externalBackupFile("stream_plain.vault")
            val exported = repository.exportBackup(backupFile, password = null) { _, _ -> }
            assertTrue(exported)

            repository.resetAllData()
            assertTrue(database.vaultDao().getAllMediaList().isEmpty())

            val result = repository.importBackup(
                streamProvider = { FileInputStream(backupFile) },
                totalBytes = backupFile.length(),
                password = null
            ) { _, _ -> }

            assertTrue(result is BackupImportResult.Success)
            assertFalse("restore_temp.zip should not exist after 1-pass streaming", File(context.cacheDir, "restore_temp.zip").exists())

            val restoredMedia = repository.getMediaById(mediaId)
            assertNotNull(restoredMedia)
            assertEquals("Pantai", restoredMedia?.name)
            assertEquals(albumId, restoredMedia?.albumId)
            assertArrayEquals(mediaBytes, File(context.filesDir, "vault_media/$mediaId").readBytes())
            assertArrayEquals(thumbBytes, File(context.filesDir, "vault_thumbnails/$mediaId").readBytes())

            backupFile.delete()
        }
    }

    @Test
    fun testStreamingBackupEncryptedAndInstantPasswordValidation() {
        runBlocking {
            val mediaId = UUID.randomUUID().toString()
            val mediaBytes = ByteArray(24_576) { ((it * 7) % 256).toByte() }
            val thumbBytes = ByteArray(1_024) { (it % 127).toByte() }
            seedMediaItem(mediaId, "Rahasia", mediaBytes, thumbBytes)

            val backupFile = externalBackupFile("stream_enc.vault")
            val exported = repository.exportBackup(backupFile, password = "SecretVault123") { _, _ -> }
            assertTrue(exported)

            repository.resetAllData()

            val noPassResult = repository.importBackup(
                streamProvider = { FileInputStream(backupFile) },
                totalBytes = backupFile.length(),
                password = null
            ) { _, _ -> }
            assertTrue(noPassResult is BackupImportResult.PasswordRequired)
            assertFalse("PasswordRequired should not stage restore_temp.zip", File(context.cacheDir, "restore_temp.zip").exists())

            val wrongPassResult = repository.importBackup(
                streamProvider = { FileInputStream(backupFile) },
                totalBytes = backupFile.length(),
                password = "WrongPassword"
            ) { _, _ -> }
            assertTrue(wrongPassResult is BackupImportResult.InvalidPassword)
            assertFalse("InvalidPassword should not stage restore_temp.zip", File(context.cacheDir, "restore_temp.zip").exists())

            val okResult = repository.importBackup(
                streamProvider = { FileInputStream(backupFile) },
                totalBytes = backupFile.length(),
                password = "SecretVault123"
            ) { _, _ -> }
            assertTrue(okResult is BackupImportResult.Success)
            assertArrayEquals(mediaBytes, File(context.filesDir, "vault_media/$mediaId").readBytes())
            assertArrayEquals(thumbBytes, File(context.filesDir, "vault_thumbnails/$mediaId").readBytes())

            backupFile.delete()
        }
    }

    @Test
    fun testStreamingRestoreSmartDeduplication() {
        runBlocking {
            val mediaId = UUID.randomUUID().toString()
            val mediaBytes = ByteArray(8_192) { (it % 97).toByte() }
            seedMediaItem(mediaId, "Identik", mediaBytes)

            val backupFile = File(context.cacheDir, "stream_dedup.vault")
            assertTrue(repository.exportBackup(backupFile) { _, _ -> })

            var finalMessage = ""
            val result = repository.importBackup(
                streamProvider = { FileInputStream(backupFile) },
                totalBytes = backupFile.length(),
                password = null
            ) { _, msg -> finalMessage = msg }

            assertTrue(result is BackupImportResult.Success)
            assertTrue("Expected skipped count in final message, got: $finalMessage", finalMessage.contains("1 dilewati"))

            backupFile.delete()
        }
    }

    @Test
    fun testStreamingRestoreFallbackWhenManifestNotFirst() {
        runBlocking {
            val mediaId = UUID.randomUUID().toString()
            val mediaBytes = "hello-fallback-zip".toByteArray(Charsets.UTF_8)
            val reorderedZip = File(context.cacheDir, "reordered.vault")

            val manifestJson = """
                {
                  "version": 1,
                  "isEncrypted": false,
                  "albums": [],
                  "media": [
                    {
                      "id": "$mediaId",
                      "name": "Reordered",
                      "type": "photo",
                      "mime": "image/jpeg",
                      "timestamp": 1700000000000,
                      "date": "28 Nov 2026",
                      "isFavorite": false,
                      "size": ${mediaBytes.size},
                      "albumId": null,
                      "hasThumbnail": false
                    }
                  ]
                }
            """.trimIndent()

            ZipOutputStream(FileOutputStream(reorderedZip)).use { zos ->
                zos.putNextEntry(ZipEntry("media/$mediaId"))
                zos.write(mediaBytes)
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("manifest.json"))
                zos.write(manifestJson.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }

            val result = repository.importBackup(
                streamProvider = { FileInputStream(reorderedZip) },
                totalBytes = reorderedZip.length(),
                password = null
            ) { _, _ -> }

            assertTrue(result is BackupImportResult.Success)
            assertArrayEquals(mediaBytes, File(context.filesDir, "vault_media/$mediaId").readBytes())
            assertFalse(File(context.cacheDir, "restore_temp.zip").exists())

            reorderedZip.delete()
        }
    }

    @Test
    fun testLargeMediaChunkedExportAndStreamingRestore() {
        runBlocking {
            val mediaId = UUID.randomUUID().toString()
            val largeBytes = ByteArray(2_621_440) { ((it * 13) % 256).toByte() } // 2.5 MB (> 2 MB threshold)
            seedMediaItem(mediaId, "VideoBesar", largeBytes)

            val backupFile = externalBackupFile("stream_large.vault")
            assertTrue(repository.exportBackup(backupFile, password = "BigVideoPass") { _, _ -> })

            repository.resetAllData()

            val result = repository.importBackup(
                streamProvider = { FileInputStream(backupFile) },
                totalBytes = backupFile.length(),
                password = "BigVideoPass"
            ) { _, _ -> }

            assertTrue(result is BackupImportResult.Success)
            assertArrayEquals(largeBytes, File(context.filesDir, "vault_media/$mediaId").readBytes())

            backupFile.delete()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun testAlbumCoversSelectsOldestMediaPerAlbum() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            runBlocking {
                val testViewModel = VaultViewModel(repository)
                val album1 = UUID.randomUUID().toString()
                val album2 = UUID.randomUUID().toString()
                database.vaultDao().insertAlbum(Album(id = album1, name = "Satu"))
                database.vaultDao().insertAlbum(Album(id = album2, name = "Dua"))

                val oldest1 = UUID.randomUUID().toString()
                val newer1 = UUID.randomUUID().toString()
                val oldest2 = UUID.randomUUID().toString()
                val ungrouped = UUID.randomUUID().toString()

                database.vaultDao().insertMediaList(
                    listOf(
                        VaultMedia(newer1, "Newer1", "photo", "image/jpeg", 2000L, "02 Jan", false, 100L, album1, true),
                        VaultMedia(oldest1, "Oldest1", "photo", "image/jpeg", 1000L, "01 Jan", false, 100L, album1, true),
                        VaultMedia(oldest2, "Oldest2", "photo", "image/jpeg", 5000L, "05 Jan", false, 100L, album2, true),
                        VaultMedia(ungrouped, "Root", "photo", "image/jpeg", 100L, "01 Jan", false, 100L, null, true)
                    )
                )

                val covers = withTimeout(5000L) {
                    testViewModel.albumCovers.first { it.size == 2 }
                }
                assertEquals(oldest1, covers[album1]?.id)
                assertEquals(oldest2, covers[album2]?.id)
                assertEquals(2, covers.size)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun testBatchThumbnailUpdateAndRepair() {
        runBlocking {
            val baos = java.io.ByteArrayOutputStream()
            val bmp = android.graphics.Bitmap.createBitmap(16, 16, android.graphics.Bitmap.Config.ARGB_8888)
            bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, baos)
            val jpegBytes = baos.toByteArray()

            val id1 = UUID.randomUUID().toString()
            val id2 = UUID.randomUUID().toString()
            seedMediaItem(id1, "Img1", jpegBytes, thumbBytes = null)
            seedMediaItem(id2, "Img2", jpegBytes, thumbBytes = null)

            repository.repairMissingThumbnails(repository.getAllMediaList())

            val updated1 = repository.getMediaById(id1)
            val updated2 = repository.getMediaById(id2)
            assertTrue(updated1?.hasThumbnail == true)
            assertTrue(updated2?.hasThumbnail == true)
            assertTrue(repository.getFastThumbnailFile(id1).exists())
            assertTrue(repository.getFastThumbnailFile(id2).exists())
        }
    }

    @Test
    fun testParallelFileChannelRestoreViaParcelFileDescriptor() {
        runBlocking {
            val albumId = UUID.randomUUID().toString()
            database.vaultDao().insertAlbum(Album(id = albumId, name = "ChannelAlbum"))

            val smallId = UUID.randomUUID().toString()
            val smallBytes = ByteArray(12_345) { (it % 211).toByte() }
            val smallThumb = ByteArray(1_024) { (it % 89).toByte() }
            seedMediaItem(smallId, "Kecil", smallBytes, smallThumb, albumId)

            val largeId = UUID.randomUUID().toString()
            val largeBytes = ByteArray(2_621_440) { ((it * 5) % 256).toByte() }
            seedMediaItem(largeId, "Besar", largeBytes, null, albumId)

            val backupFile = externalBackupFile("pfd_channel.vault")
            assertTrue(repository.exportBackup(backupFile, password = "ChannelPass") { _, _ -> })

            repository.resetAllData()

            val noPass = repository.importBackup(
                pfdProvider = { ParcelFileDescriptor.open(backupFile, ParcelFileDescriptor.MODE_READ_ONLY) },
                streamProvider = { throw AssertionError("streamProvider should not be called when FileChannel succeeds") },
                totalBytes = backupFile.length(),
                password = null
            ) { _, _ -> }
            assertTrue(noPass is BackupImportResult.PasswordRequired)

            val wrongPass = repository.importBackup(
                pfdProvider = { ParcelFileDescriptor.open(backupFile, ParcelFileDescriptor.MODE_READ_ONLY) },
                streamProvider = { throw AssertionError("streamProvider should not be called when FileChannel succeeds") },
                totalBytes = backupFile.length(),
                password = "Wrong"
            ) { _, _ -> }
            assertTrue(wrongPass is BackupImportResult.InvalidPassword)

            val ok = repository.importBackup(
                pfdProvider = { ParcelFileDescriptor.open(backupFile, ParcelFileDescriptor.MODE_READ_ONLY) },
                streamProvider = { throw AssertionError("streamProvider should not be called when FileChannel succeeds") },
                totalBytes = backupFile.length(),
                password = "ChannelPass"
            ) { _, _ -> }
            assertTrue(ok is BackupImportResult.Success)
            assertFalse("restore_temp.zip must not exist", File(context.cacheDir, "restore_temp.zip").exists())

            assertArrayEquals(smallBytes, File(context.filesDir, "vault_media/$smallId").readBytes())
            assertArrayEquals(smallThumb, File(context.filesDir, "vault_thumbnails/$smallId").readBytes())
            assertArrayEquals(largeBytes, File(context.filesDir, "vault_media/$largeId").readBytes())

            backupFile.delete()
        }
    }

    @Test
    fun testZipChannelReaderZip64OffsetOver4GB() {
        val sparseFile = externalBackupFile("zip64_sparse.vault")
        val entryName = "media/zip64_item"
        val nameBytes = entryName.toByteArray(Charsets.UTF_8)
        val payload = "zip64-payload-over-4gb".toByteArray(Charsets.UTF_8)
        val crc = CRC32().apply { update(payload) }.value.toInt()
        val dataOffset = 4_295_000_000L // > 4 GiB

        try {
            RandomAccessFile(sparseFile, "rw").use { raf ->
                val lfh = ByteBuffer.allocate(30 + nameBytes.size).order(ByteOrder.LITTLE_ENDIAN).apply {
                    putInt(0x04034b50)
                    putShort(45) // version needed 4.5
                    putShort(0x0800.toShort()) // UTF-8
                    putShort(0) // STORED
                    putShort(0)
                    putShort(0)
                    putInt(crc)
                    putInt(payload.size)
                    putInt(payload.size)
                    putShort(nameBytes.size.toShort())
                    putShort(0)
                    put(nameBytes)
                }
                raf.seek(dataOffset)
                raf.write(lfh.array())
                raf.write(payload)

                val cdOffset = raf.filePointer
                val cdSize = 46 + nameBytes.size + 12
                val cd = ByteBuffer.allocate(cdSize).order(ByteOrder.LITTLE_ENDIAN).apply {
                    putInt(0x02014b50)
                    putShort(45)
                    putShort(45)
                    putShort(0x0800.toShort())
                    putShort(0) // STORED
                    putShort(0)
                    putShort(0)
                    putInt(crc)
                    putInt(payload.size)
                    putInt(payload.size)
                    putShort(nameBytes.size.toShort())
                    putShort(12) // ZIP64 extra field length
                    putShort(0)
                    putShort(0)
                    putShort(0)
                    putInt(0)
                    putInt(-1) // 0xFFFFFFFF sentinel -> read 64-bit offset from extra 0x0001
                    put(nameBytes)
                    putShort(0x0001)
                    putShort(8)
                    putLong(dataOffset)
                }
                raf.write(cd.array())

                val zip64EocdOffset = raf.filePointer
                val z64Eocd = ByteBuffer.allocate(56).order(ByteOrder.LITTLE_ENDIAN).apply {
                    putInt(0x06064b50)
                    putLong(44L)
                    putShort(45)
                    putShort(45)
                    putInt(0)
                    putInt(0)
                    putLong(1L)
                    putLong(1L)
                    putLong(cdSize.toLong())
                    putLong(cdOffset)
                }
                raf.write(z64Eocd.array())

                val z64Loc = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN).apply {
                    putInt(0x07064b50)
                    putInt(0)
                    putLong(zip64EocdOffset)
                    putInt(1)
                }
                raf.write(z64Loc.array())

                val eocd = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN).apply {
                    putInt(0x06054b50)
                    putShort(0)
                    putShort(0)
                    putShort(1)
                    putShort(1)
                    putInt(-1) // 0xFFFFFFFF
                    putInt(-1) // 0xFFFFFFFF
                    putShort(0)
                }
                raf.write(eocd.array())
            }

            RandomAccessFile(sparseFile, "r").use { raf ->
                val reader = ZipChannelReader.open(raf.channel)
                val entry = reader.getEntry(entryName)
                assertNotNull(entry)
                val actual = reader.openEntryStream(entry!!).use { it.readBytes() }
                assertArrayEquals(payload, actual)
            }
        } finally {
            sparseFile.delete()
        }
    }
}
