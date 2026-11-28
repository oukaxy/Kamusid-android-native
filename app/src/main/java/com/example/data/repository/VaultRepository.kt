package com.example.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import com.example.data.local.VaultDao
import com.example.data.model.Album
import com.example.data.model.Setting
import com.example.data.model.VaultMedia
import com.example.util.CryptoUtils
import com.example.util.ZipChannelReader
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

sealed class BackupImportResult {
    object Success : BackupImportResult()
    object PasswordRequired : BackupImportResult()
    object InvalidPassword : BackupImportResult()
    data class Error(val message: String) : BackupImportResult()
}

class VaultRepository(
    val context: Context,
    private val vaultDao: VaultDao
) {
    private val mediaDir = File(context.filesDir, "vault_media").apply { mkdirs() }
    private val thumbDir = File(context.filesDir, "vault_thumbnails").apply { mkdirs() }

    // Flow API for observing data reactively
    val allAlbums: Flow<List<Album>> = vaultDao.getAllAlbums()
    val allMedia: Flow<List<VaultMedia>> = vaultDao.getAllMedia()

    // Fast check for plain unencrypted media file via magic bytes
    private fun isPlainMediaFile(file: File): Boolean {
        if (!file.exists() || file.length() < 8) return false
        try {
            FileInputStream(file).use { fis ->
                val header = ByteArray(12)
                val read = fis.read(header)
                if (read < 8) return false

                // JPEG: FF D8 FF
                if (header[0] == 0xFF.toByte() && header[1] == 0xD8.toByte() && header[2] == 0xFF.toByte()) {
                    return true
                }
                // PNG: 89 50 4E 47
                if (header[0] == 0x89.toByte() && header[1] == 0x50.toByte() && header[2] == 0x4E.toByte() && header[3] == 0x47.toByte()) {
                    return true
                }
                // GIF: GIF8
                if (header[0] == 'G'.code.toByte() && header[1] == 'I'.code.toByte() && header[2] == 'F'.code.toByte() && header[3] == '8'.code.toByte()) {
                    return true
                }
                // WEBP: "RIFF"
                if (header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() && header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte()) {
                    return true
                }
                // MP4 / MOV / M4V / 3GP: starts with "....ftyp" or "....moov" or "....mdat"
                if ((header[4] == 'f'.code.toByte() && header[5] == 't'.code.toByte() && header[6] == 'y'.code.toByte() && header[7] == 'p'.code.toByte()) ||
                    (header[4] == 'm'.code.toByte() && header[5] == 'o'.code.toByte() && header[6] == 'o'.code.toByte() && header[7] == 'v'.code.toByte()) ||
                    (header[4] == 'm'.code.toByte() && header[5] == 'd'.code.toByte() && header[6] == 'a'.code.toByte() && header[7] == 't'.code.toByte())) {
                    return true
                }
                // Matroska / MKV / WebM: 1A 45 DF A3
                if (header[0] == 0x1A.toByte() && header[1] == 0x45.toByte() && header[2] == 0xDF.toByte() && header[3] == 0xA3.toByte()) {
                    return true
                }
            }
        } catch (e: Exception) {}
        return false
    }

    // Direct resolution: If file is already valid plain media, return immediately without caching or copying!
    fun getMediaFile(id: String): File {
        val encFile = File(mediaDir, id)
        if (!encFile.exists()) return encFile
        // Fast-path: If media is already a playable video/image, return directly (instant 0ms playback!)
        if (isPlainMediaFile(encFile)) return encFile

        val decFile = File(context.cacheDir, "dec_$id")
        if (!decFile.exists() || decFile.lastModified() < encFile.lastModified()) {
            try {
                CryptoUtils.decryptFile(encFile, decFile, context)
            } catch (e: Exception) {
                try { encFile.copyTo(decFile, overwrite = true) } catch (ex: Exception) {}
            }
        }
        return if (decFile.exists() && decFile.length() > 0) decFile else encFile
    }

    // Zero-I/O path helper for UI grid items where thumbnail is already generated as plain JPEG
    fun getFastThumbnailFile(id: String): File = File(thumbDir, id)

    suspend fun resolveMediaFile(id: String): File = withContext(Dispatchers.IO) {
        getMediaFile(id)
    }

    fun getThumbnailFile(id: String): File {
        val encFile = File(thumbDir, id)
        if (!encFile.exists()) return encFile
        // Fast-path: Thumbnails are always saved as JPEG files directly; return directly without disk copy!
        if (isPlainMediaFile(encFile)) return encFile

        val decFile = File(context.cacheDir, "dec_thumb_$id")
        if (!decFile.exists() || decFile.lastModified() < encFile.lastModified()) {
            try {
                CryptoUtils.decryptFile(encFile, decFile, context)
            } catch (e: Exception) {
                try { encFile.copyTo(decFile, overwrite = true) } catch (ex: Exception) {}
            }
        }
        return if (decFile.exists() && decFile.length() > 0) decFile else encFile
    }

    // Album DAO helpers
    suspend fun createAlbum(name: String) = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        vaultDao.insertAlbum(Album(id = id, name = name))
    }

    suspend fun renameAlbum(id: String, newName: String) = withContext(Dispatchers.IO) {
        vaultDao.insertAlbum(Album(id = id, name = newName))
    }

    suspend fun deleteAlbum(id: String) = withContext(Dispatchers.IO) {
        vaultDao.deleteAlbumAndUntagMedia(id)
    }

    // Media DAO helpers
    suspend fun getMediaById(id: String): VaultMedia? = withContext(Dispatchers.IO) {
        vaultDao.getMediaById(id)
    }

    suspend fun getAllMediaList(): List<VaultMedia> = withContext(Dispatchers.IO) {
        vaultDao.getAllMediaList()
    }

    suspend fun toggleFavorite(id: String) = withContext(Dispatchers.IO) {
        vaultDao.toggleFavoriteById(id)
    }

    private val isRepairingThumbnails = java.util.concurrent.atomic.AtomicBoolean(false)

    // Auto-repair missing thumbnails in background with batched Room updates to prevent repeated gallery recompositions
    suspend fun repairMissingThumbnails(mediaList: List<VaultMedia>) = withContext(Dispatchers.IO) {
        if (!isRepairingThumbnails.compareAndSet(false, true)) {
            return@withContext
        }
        val repairedBatch = mutableListOf<String>()
        try {
            val missing = mediaList.filter { !it.hasThumbnail }
            if (missing.isEmpty()) return@withContext

            for (m in missing) {
                coroutineContext.ensureActive()
                val readableFile = getMediaFile(m.id)
                if (readableFile.exists() && readableFile.length() > 0) {
                    val genSuccess = try {
                        if (m.type == "video") {
                            generateVideoThumbnail(readableFile, m.id)
                        } else {
                            generateImageThumbnail(readableFile, m.id)
                        }
                    } catch (e: Exception) {
                        false
                    }
                    if (genSuccess) {
                        repairedBatch.add(m.id)
                        if (repairedBatch.size >= 15) {
                            vaultDao.updateMediaThumbnailsBatch(repairedBatch.toList(), true)
                            repairedBatch.clear()
                        }
                    }
                }
                kotlinx.coroutines.delay(10)
            }
        } finally {
            if (repairedBatch.isNotEmpty()) {
                withContext(kotlinx.coroutines.NonCancellable) {
                    vaultDao.updateMediaThumbnailsBatch(repairedBatch.toList(), true)
                }
            }
            isRepairingThumbnails.set(false)
        }
    }

    suspend fun moveMediaToAlbum(ids: List<String>, albumId: String?) = withContext(Dispatchers.IO) {
        vaultDao.updateMediaAlbum(ids, albumId)
    }

    suspend fun deleteMedia(id: String) = withContext(Dispatchers.IO) {
        // Delete encrypted storage files
        val encFile = File(mediaDir, id)
        if (encFile.exists()) encFile.delete()

        val encThumb = File(thumbDir, id)
        if (encThumb.exists()) encThumb.delete()

        // Delete decrypted cache files
        File(context.cacheDir, "dec_$id").delete()
        File(context.cacheDir, "dec_thumb_$id").delete()

        vaultDao.deleteMediaById(id)
    }

    // Settings helpers
    suspend fun saveSetting(key: String, value: String) = withContext(Dispatchers.IO) {
        vaultDao.insertSetting(Setting(key, value))
    }

    suspend fun getSetting(key: String): String? = withContext(Dispatchers.IO) {
        vaultDao.getSetting(key)?.value
    }

    suspend fun deleteSetting(key: String) = withContext(Dispatchers.IO) {
        vaultDao.deleteSetting(key)
    }

    // Save Media from System Photo Picker URI secure copy
    suspend fun addMediaFromUri(uri: Uri, albumId: String?): Boolean = withContext(Dispatchers.IO) {
        try {
            val contentResolver = context.contentResolver
            val mimeType = contentResolver.getType(uri) ?: "image/jpeg"
            val isVideo = mimeType.startsWith("video/")
            val isGif = mimeType == "image/gif"
            val type = when {
                isGif -> "gif"
                isVideo -> "video"
                else -> "photo"
            }

            // Get original name safely without corrupting titles containing dots
            var originalName = "Media_${System.currentTimeMillis()}"
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (nameIndex != -1 && cursor.moveToFirst()) {
                    val rawName = cursor.getString(nameIndex)
                    if (!rawName.isNullOrBlank()) {
                        val knownExtensions = setOf("jpg", "jpeg", "png", "gif", "bmp", "webp", "heic", "heif", "mp4", "mkv", "mov", "avi", "3gp", "webm", "m4v")
                        val ext = rawName.substringAfterLast(".", "").lowercase()
                        originalName = if (knownExtensions.contains(ext) && rawName.contains(".")) {
                            rawName.substringBeforeLast(".")
                        } else {
                            rawName
                        }
                    }
                }
            }

            val id = UUID.randomUUID().toString()
            val targetFile = File(mediaDir, id)

            // Copy file securely to app private directory
            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(targetFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext false

            val size = targetFile.length()
            val timestamp = System.currentTimeMillis()
            val dateStr = java.text.SimpleDateFormat("dd MMM yyyy", java.util.Locale("id", "ID")).format(java.util.Date(timestamp))

            // Generate thumbnail
            var hasThumbnail = false
            try {
                if (isVideo) {
                    hasThumbnail = generateVideoThumbnail(targetFile, id)
                } else {
                    hasThumbnail = generateImageThumbnail(targetFile, id)
                }
            } catch (e: Exception) {
                Log.e("VaultRepository", "Thumbnail generation failed: ${e.message}")
            }

            val media = VaultMedia(
                id = id,
                name = originalName,
                type = type,
                mime = mimeType,
                timestamp = timestamp,
                date = dateStr,
                isFavorite = false,
                size = size,
                albumId = albumId,
                hasThumbnail = hasThumbnail
            )
            vaultDao.insertMedia(media)
            return@withContext true
        } catch (e: Exception) {
            Log.e("VaultRepository", "Error adding media: ${e.message}")
            return@withContext false
        }
    }

    // Thumbnail Generators
    private fun generateImageThumbnail(sourceFile: File, id: String): Boolean {
        try {
            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeFile(sourceFile.absolutePath, options)

            // Calculate sample size (target around 200px)
            var sampleSize = 1
            while ((options.outWidth / sampleSize) > 400 || (options.outHeight / sampleSize) > 400) {
                sampleSize *= 2
            }

            options.inJustDecodeBounds = false
            options.inSampleSize = sampleSize

            val decoded = BitmapFactory.decodeFile(sourceFile.absolutePath, options) ?: return false

            // Auto rotate based on Exif
            val rotated = try {
                val exif = ExifInterface(sourceFile.absolutePath)
                val orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                val matrix = Matrix()
                when (orientation) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                    ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                    ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            } catch (e: Exception) {
                decoded
            }

            // Crop to center square
            val squareSide = minOf(rotated.width, rotated.height)
            val cropped = Bitmap.createBitmap(
                rotated,
                (rotated.width - squareSide) / 2,
                (rotated.height - squareSide) / 2,
                squareSide,
                squareSide
            )

            // Resize to 200x200
            val resized = Bitmap.createScaledBitmap(cropped, 200, 200, true)

            val thumbFile = File(thumbDir, id)
            FileOutputStream(thumbFile).use { out ->
                resized.compress(Bitmap.CompressFormat.JPEG, 70, out)
            }
            return true
        } catch (e: Exception) {
            Log.e("VaultRepository", "Image thumb failed: ${e.message}")
            return false
        }
    }

    private fun generateVideoThumbnail(sourceFile: File, id: String): Boolean {
        var retriever: MediaMetadataRetriever? = null
        try {
            retriever = MediaMetadataRetriever()
            retriever.setDataSource(sourceFile.absolutePath)

            // Retrieve frame at 0.5s or 1.0s
            var frame = retriever.getFrameAtTime(1000000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)

            if (frame == null) {
                // Fallback to custom canvas placeholder
                frame = createVideoFallbackBitmap()
            }

            // Crop to square
            val squareSide = minOf(frame.width, frame.height)
            val cropped = Bitmap.createBitmap(
                frame,
                (frame.width - squareSide) / 2,
                (frame.height - squareSide) / 2,
                squareSide,
                squareSide
            )

            // Resize to 200x200
            val resized = Bitmap.createScaledBitmap(cropped, 200, 200, true)

            val thumbFile = File(thumbDir, id)
            FileOutputStream(thumbFile).use { out ->
                resized.compress(Bitmap.CompressFormat.JPEG, 70, out)
            }
            return true
        } catch (e: Exception) {
            Log.e("VaultRepository", "Video thumb failed: ${e.message}")
            // Fallback placeholder
            try {
                val fallback = createVideoFallbackBitmap()
                val thumbFile = File(thumbDir, id)
                FileOutputStream(thumbFile).use { out ->
                    fallback.compress(Bitmap.CompressFormat.JPEG, 70, out)
                }
                return true
            } catch (ex: Exception) {
                return false
            }
        } finally {
            try {
                retriever?.release()
            } catch (e: Exception) {}
        }
    }

    private fun createVideoFallbackBitmap(): Bitmap {
        val b = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(b)
        val paint = Paint()

        // Background
        paint.color = Color.parseColor("#1a1a24")
        canvas.drawRect(0f, 0f, 200f, 200f, paint)

        // Circle outline
        paint.color = Color.parseColor("#c9a84c")
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4f
        canvas.drawCircle(100f, 100f, 40f, paint)

        // Triangle play
        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#c9a84c")
        val path = android.graphics.Path().apply {
            moveTo(90f, 80f)
            lineTo(90f, 120f)
            lineTo(120f, 100f)
            close()
        }
        canvas.drawPath(path, paint)
        return b
    }

    // Helper for SHA-256 integrity checksum
    private fun calculateSHA256(file: File): String {
        if (!file.exists()) return ""
        val md = java.security.MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buffer = ByteArray(8192)
            var bytesRead: Int
            while (fis.read(buffer).also { bytesRead = it } != -1) {
                md.update(buffer, 0, bytesRead)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    // Helper for usable disk space check
    private fun getAvailableStorageBytes(file: File): Long {
        val dir = if (file.isDirectory) file else (file.parentFile ?: context.filesDir)
        return dir.usableSpace
    }

    private val smallEntryThresholdBytes = 2L * 1024L * 1024L // 2 MB
    private val streamBufferBytes = 524_288 // 512 KB
    private val zipStreamIoBufferBytes = 1_048_576 // 1 MB

    private val aesCbcCipherThreadLocal = ThreadLocal.withInitial {
        javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding")
    }

    private class CountingInputStream(input: InputStream) : FilterInputStream(input) {
        @Volatile
        var bytesRead: Long = 0L
            private set

        override fun read(): Int {
            val b = super.read()
            if (b != -1) bytesRead++
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = super.read(b, off, len)
            if (n > 0) bytesRead += n
            return n
        }

        override fun skip(n: Long): Long {
            val skipped = super.skip(n)
            if (skipped > 0) bytesRead += skipped
            return skipped
        }
    }

    private data class ExportSourceTask(
        val entryName: String,
        val file: File,
        val mediaIndex: Int,
        val totalMediaCount: Int,
        val displayName: String,
        val rawSize: Long
    )

    private class StreamChunk(
        val data: ByteArray,
        val length: Int,
        val rawBytes: Int
    )

    private sealed class PreparedExportEntry {
        abstract val task: ExportSourceTask

        class InMemory(
            override val task: ExportSourceTask,
            val data: ByteArray,
            val length: Int
        ) : PreparedExportEntry()

        class Streamed(
            override val task: ExportSourceTask,
            val chunks: Channel<StreamChunk>
        ) : PreparedExportEntry()
    }

    private data class ParsedManifest(
        val albums: List<Album>,
        val rawMediaJsonArray: JSONArray,
        val mediaMap: Map<String, JSONObject>,
        val isEncrypted: Boolean,
        val backupSecretKey: javax.crypto.spec.SecretKeySpec?
    )

    private sealed class ManifestParseResult {
        data class Ok(val manifest: ParsedManifest) : ManifestParseResult()
        data class Err(val error: BackupImportResult) : ManifestParseResult()
    }

    private sealed class EntryTarget {
        object Ignore : EntryTarget()
        object SkipIdentical : EntryTarget()
        data class Extract(val targetFile: File, val isMedia: Boolean) : EntryTarget()
    }

    private class SmallStreamTask(
        val targetFile: File,
        val rawBytes: ByteArray,
        val isEncrypted: Boolean
    )

    // Backup Engine: 1-pass ZIP streaming with bounded lookahead read/encrypt pipeline & 1MB output buffer
    suspend fun exportBackup(
        outputStream: java.io.OutputStream,
        password: String? = null,
        onProgress: (Float, String) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            coroutineContext.ensureActive()
            onProgress(0.05f, "Memeriksa data galeri...")
            val albums = vaultDao.getAllAlbumsList()
            val media = vaultDao.getAllMediaList()

            val totalMediaBytes = media.sumOf { m ->
                val f = File(mediaDir, m.id)
                if (f.exists()) f.length() else 0L
            }

            coroutineContext.ensureActive()
            onProgress(0.08f, "Menyiapkan manifest cadangan...")

            val isEncrypted = !password.isNullOrBlank()
            var backupSecretKey: javax.crypto.spec.SecretKeySpec? = null
            var backupIv: ByteArray? = null

            val json = JSONObject().apply {
                put("version", 1)
                put("created", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).format(java.util.Date()))
                put("isEncrypted", isEncrypted)

                val buildPayload = {
                    JSONObject().apply {
                        val albArray = JSONArray()
                        albums.forEach { a ->
                            albArray.put(JSONObject().apply {
                                put("id", a.id)
                                put("name", a.name)
                                put("createdAt", a.createdAt)
                            })
                        }
                        put("albums", albArray)

                        val medArray = JSONArray()
                        media.forEach { m ->
                            medArray.put(JSONObject().apply {
                                put("id", m.id)
                                put("name", m.name)
                                put("type", m.type)
                                put("mime", m.mime)
                                put("timestamp", m.timestamp)
                                put("date", m.date)
                                put("isFavorite", m.isFavorite)
                                put("size", m.size)
                                put("albumId", m.albumId ?: JSONObject.NULL)
                                put("hasThumbnail", m.hasThumbnail)
                            })
                        }
                        put("media", medArray)
                    }
                }

                if (isEncrypted) {
                    val saltBytes = ByteArray(16)
                    java.security.SecureRandom().nextBytes(saltBytes)
                    backupIv = ByteArray(16)
                    java.security.SecureRandom().nextBytes(backupIv)

                    backupSecretKey = CryptoUtils.deriveBackupKey(password!!, saltBytes)

                    val verifierText = "KAMUS_VAULT_PROTECTED_2026"
                    val encryptedVerifier = CryptoUtils.encryptBytes(verifierText.toByteArray(Charsets.UTF_8), backupSecretKey!!, backupIv!!)
                    val encryptedPayloadBytes = CryptoUtils.encryptBytes(buildPayload().toString().toByteArray(Charsets.UTF_8), backupSecretKey!!, backupIv!!)

                    put("salt", CryptoUtils.bytesToHex(saltBytes))
                    put("iv", CryptoUtils.bytesToHex(backupIv!!))
                    put("verifier", CryptoUtils.bytesToHex(encryptedVerifier))
                    put("encryptedPayload", CryptoUtils.bytesToHex(encryptedPayloadBytes))
                } else {
                    val payload = buildPayload()
                    put("albums", payload.getJSONArray("albums"))
                    put("media", payload.getJSONArray("media"))
                }
            }

            val exportTasks = mutableListOf<ExportSourceTask>()
            media.forEachIndexed { index, m ->
                val file = File(mediaDir, m.id)
                if (file.exists()) {
                    exportTasks.add(
                        ExportSourceTask(
                            entryName = "media/${m.id}",
                            file = file,
                            mediaIndex = index,
                            totalMediaCount = media.size,
                            displayName = m.name,
                            rawSize = file.length()
                        )
                    )
                }
                val thumbFile = File(thumbDir, m.id)
                if (thumbFile.exists()) {
                    exportTasks.add(
                        ExportSourceTask(
                            entryName = "thumbnails/${m.id}",
                            file = thumbFile,
                            mediaIndex = index,
                            totalMediaCount = media.size,
                            displayName = m.name,
                            rawSize = 0L // Progress tracks media bytes
                        )
                    )
                }
            }

            ZipOutputStream(BufferedOutputStream(outputStream, zipStreamIoBufferBytes)).use { zos ->
                zos.setLevel(java.util.zip.Deflater.BEST_COMPRESSION)
                zos.putNextEntry(ZipEntry("manifest.json"))
                zos.write(json.toString().toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                zos.setLevel(java.util.zip.Deflater.NO_COMPRESSION)

                if (exportTasks.isNotEmpty()) {
                    val totalBytesTarget = totalMediaBytes.coerceAtLeast(1L)
                    val semaphore = Semaphore(4)
                    val orderedQueue = Channel<Deferred<PreparedExportEntry>>(capacity = 6)

                    coroutineScope {
                        val exportScope = this
                        launch(Dispatchers.IO) {
                            try {
                                for (task in exportTasks) {
                                    ensureActive()
                                    semaphore.acquire()
                                    val deferred = exportScope.async(Dispatchers.IO) {
                                        if (task.file.length() <= smallEntryThresholdBytes) {
                                            try {
                                                val plainBytes = task.file.readBytes()
                                                if (isEncrypted && backupSecretKey != null && backupIv != null) {
                                                    val cipher = aesCbcCipherThreadLocal.get()!!
                                                    cipher.init(
                                                        javax.crypto.Cipher.ENCRYPT_MODE,
                                                        backupSecretKey!!,
                                                        javax.crypto.spec.IvParameterSpec(backupIv!!)
                                                    )
                                                    val cipherText = cipher.doFinal(plainBytes)
                                                    val combined = ByteArray(backupIv!!.size + cipherText.size)
                                                    System.arraycopy(backupIv!!, 0, combined, 0, backupIv!!.size)
                                                    System.arraycopy(cipherText, 0, combined, backupIv!!.size, cipherText.size)
                                                    PreparedExportEntry.InMemory(task, combined, combined.size)
                                                } else {
                                                    PreparedExportEntry.InMemory(task, plainBytes, plainBytes.size)
                                                }
                                            } finally {
                                                semaphore.release()
                                            }
                                        } else {
                                            val chunkChannel = Channel<StreamChunk>(capacity = 6)
                                            exportScope.launch(Dispatchers.IO) {
                                                try {
                                                    val readBuf = ByteArray(streamBufferBytes)
                                                    if (isEncrypted && backupSecretKey != null && backupIv != null) {
                                                        chunkChannel.send(StreamChunk(backupIv!!.copyOf(), backupIv!!.size, 0))
                                                        val cipher = aesCbcCipherThreadLocal.get()!!
                                                        cipher.init(
                                                            javax.crypto.Cipher.ENCRYPT_MODE,
                                                            backupSecretKey!!,
                                                            javax.crypto.spec.IvParameterSpec(backupIv!!)
                                                        )
                                                        val encBuf = ByteArray(streamBufferBytes + 256)
                                                        FileInputStream(task.file).use { input ->
                                                            var read: Int
                                                            while (input.read(readBuf).also { read = it } != -1) {
                                                                ensureActive()
                                                                val encLen = cipher.update(readBuf, 0, read, encBuf, 0)
                                                                if (encLen > 0) {
                                                                    chunkChannel.send(StreamChunk(encBuf.copyOf(encLen), encLen, read))
                                                                } else if (read > 0) {
                                                                    chunkChannel.send(StreamChunk(ByteArray(0), 0, read))
                                                                }
                                                            }
                                                            val finalLen = cipher.doFinal(encBuf, 0)
                                                            if (finalLen > 0) {
                                                                chunkChannel.send(StreamChunk(encBuf.copyOf(finalLen), finalLen, 0))
                                                            }
                                                        }
                                                    } else {
                                                        FileInputStream(task.file).use { input ->
                                                            var read: Int
                                                            while (input.read(readBuf).also { read = it } != -1) {
                                                                ensureActive()
                                                                chunkChannel.send(StreamChunk(readBuf.copyOf(read), read, read))
                                                            }
                                                        }
                                                    }
                                                } catch (e: Throwable) {
                                                    chunkChannel.close(e)
                                                    throw e
                                                } finally {
                                                    chunkChannel.close()
                                                    semaphore.release()
                                                }
                                            }
                                            PreparedExportEntry.Streamed(task, chunkChannel)
                                        }
                                    }
                                    orderedQueue.send(deferred)
                                }
                            } finally {
                                orderedQueue.close()
                            }
                        }

                        var writtenBytes = 0L
                        var lastProgressTime = 0L
                        val actionLabel = if (isEncrypted) "Mengemas & Mengenkripsi" else "Mengemas"

                        for (deferred in orderedQueue) {
                            ensureActive()
                            val prepared = deferred.await()
                            val task = prepared.task
                            zos.putNextEntry(ZipEntry(task.entryName))
                            when (prepared) {
                                is PreparedExportEntry.InMemory -> {
                                    if (prepared.length > 0) {
                                        zos.write(prepared.data, 0, prepared.length)
                                    }
                                    writtenBytes += task.rawSize
                                    val now = System.currentTimeMillis()
                                    if (task.rawSize > 0L && now - lastProgressTime > 200) {
                                        lastProgressTime = now
                                        val progress = 0.08f + (writtenBytes.toFloat() / totalBytesTarget * 0.88f).coerceIn(0f, 0.88f)
                                        val mbText = String.format(java.util.Locale.US, "%.1f", writtenBytes / (1024f * 1024f))
                                        onProgress(progress, "$actionLabel ${task.mediaIndex + 1}/${task.totalMediaCount} ($mbText MB): ${task.displayName}")
                                    }
                                }
                                is PreparedExportEntry.Streamed -> {
                                    for (chunk in prepared.chunks) {
                                        ensureActive()
                                        if (chunk.length > 0) {
                                            zos.write(chunk.data, 0, chunk.length)
                                        }
                                        if (task.rawSize > 0L && chunk.rawBytes > 0) {
                                            writtenBytes += chunk.rawBytes
                                            val now = System.currentTimeMillis()
                                            if (now - lastProgressTime > 200) {
                                                lastProgressTime = now
                                                val progress = 0.08f + (writtenBytes.toFloat() / totalBytesTarget * 0.88f).coerceIn(0f, 0.88f)
                                                val mbText = String.format(java.util.Locale.US, "%.1f", writtenBytes / (1024f * 1024f))
                                                onProgress(progress, "$actionLabel ${task.mediaIndex + 1}/${task.totalMediaCount} ($mbText MB): ${task.displayName}")
                                            }
                                        }
                                    }
                                }
                            }
                            zos.closeEntry()
                        }
                    }
                }

                zos.flush()
                onProgress(0.98f, "Menyelesaikan arsip cadangan...")
            }

            onProgress(1.0f, "Ekspor cadangan selesai!")
            return@withContext true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e("VaultRepository", "Backup failed: ${e.message}", e)
            return@withContext false
        }
    }

    suspend fun exportBackup(
        outputFile: File,
        password: String? = null,
        onProgress: (Float, String) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            FileOutputStream(outputFile).use { fos ->
                return@withContext exportBackup(fos, password, onProgress)
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            return@withContext false
        }
    }

    private fun parseAlbumsFromArray(albArray: JSONArray): List<Album> {
        return (0 until albArray.length()).map { i ->
            val albJson = albArray.getJSONObject(i)
            Album(
                id = albJson.optString("id", UUID.randomUUID().toString()),
                name = albJson.optString("name", "Album"),
                createdAt = albJson.optLong("createdAt", System.currentTimeMillis())
            )
        }
    }

    private fun parseManifestJson(manifestText: String, password: String?): ManifestParseResult {
        val manifestJson = JSONObject(manifestText)
        val isEncrypted = manifestJson.optBoolean("isEncrypted", false)

        var backupSecretKey: javax.crypto.spec.SecretKeySpec? = null
        val albumsToRestore: List<Album>
        val rawMediaJsonArray: JSONArray

        if (isEncrypted) {
            if (password.isNullOrBlank()) {
                return ManifestParseResult.Err(BackupImportResult.PasswordRequired)
            }

            val saltHex = manifestJson.optString("salt")
            val ivHex = manifestJson.optString("iv")
            val verifierHex = manifestJson.optString("verifier")
            val encryptedPayloadHex = manifestJson.optString("encryptedPayload")

            if (saltHex.isBlank() || ivHex.isBlank() || verifierHex.isBlank()) {
                return ManifestParseResult.Err(BackupImportResult.Error("Data terenkripsi tidak lengkap"))
            }

            val saltBytes = CryptoUtils.hexToBytes(saltHex)
            val ivBytes = CryptoUtils.hexToBytes(ivHex)
            backupSecretKey = CryptoUtils.deriveBackupKey(password, saltBytes)

            val verifierDecrypted = try {
                val verifierBytes = CryptoUtils.decryptBytes(CryptoUtils.hexToBytes(verifierHex), backupSecretKey, ivBytes)
                String(verifierBytes, Charsets.UTF_8)
            } catch (e: Exception) {
                ""
            }

            if (verifierDecrypted != "KAMUS_VAULT_PROTECTED_2026") {
                return ManifestParseResult.Err(BackupImportResult.InvalidPassword)
            }

            val payloadText = try {
                val payloadBytes = CryptoUtils.decryptBytes(CryptoUtils.hexToBytes(encryptedPayloadHex), backupSecretKey, ivBytes)
                String(payloadBytes, Charsets.UTF_8)
            } catch (e: Exception) {
                return ManifestParseResult.Err(BackupImportResult.InvalidPassword)
            }

            val payloadJson = JSONObject(payloadText)
            albumsToRestore = parseAlbumsFromArray(payloadJson.optJSONArray("albums") ?: JSONArray())
            rawMediaJsonArray = payloadJson.optJSONArray("media") ?: JSONArray()
        } else {
            albumsToRestore = parseAlbumsFromArray(manifestJson.optJSONArray("albums") ?: JSONArray())
            rawMediaJsonArray = manifestJson.optJSONArray("media") ?: JSONArray()
        }

        val mediaMap = mutableMapOf<String, JSONObject>()
        for (i in 0 until rawMediaJsonArray.length()) {
            val item = rawMediaJsonArray.getJSONObject(i)
            val id = item.optString("id")
            if (id.isNotBlank()) {
                mediaMap[id] = item
            }
        }

        return ManifestParseResult.Ok(
            ParsedManifest(
                albums = albumsToRestore,
                rawMediaJsonArray = rawMediaJsonArray,
                mediaMap = mediaMap,
                isEncrypted = isEncrypted,
                backupSecretKey = backupSecretKey
            )
        )
    }

    private fun resolveTargetEntry(entryName: String, mediaMap: Map<String, JSONObject>): EntryTarget {
        val (targetFile, isMedia) = when {
            entryName.startsWith("media/") -> File(mediaDir, entryName.removePrefix("media/")) to true
            entryName.startsWith("thumbnails/") -> File(thumbDir, entryName.removePrefix("thumbnails/")) to false
            else -> return EntryTarget.Ignore
        }

        val id = targetFile.name
        val meta = mediaMap[id]
        val expectedSize = meta?.optLong("size", -1L) ?: -1L

        // Smart Deduplication: If file is already present with correct size, skip writing!
        val isAlreadyIdentical = if (isMedia && expectedSize > 0L) {
            targetFile.exists() && targetFile.length() == expectedSize
        } else {
            targetFile.exists() && targetFile.length() > 0L
        }

        return if (isAlreadyIdentical) {
            EntryTarget.SkipIdentical
        } else {
            EntryTarget.Extract(targetFile, isMedia)
        }
    }

    private fun buildRestoredMediaList(rawMediaJsonArray: JSONArray): List<VaultMedia> {
        return (0 until rawMediaJsonArray.length()).map { i ->
            val medJson = rawMediaJsonArray.getJSONObject(i)
            val id = medJson.optString("id", UUID.randomUUID().toString())
            val targetFile = File(mediaDir, id)
            val thumbFile = File(thumbDir, id)
            val name = medJson.optString("name", "Media_$id")
            val type = medJson.optString("type", if (name.endsWith(".mp4") || name.endsWith(".mkv") || name.endsWith(".mov")) "video" else "photo")
            val mime = medJson.optString("mime", if (type == "video") "video/mp4" else "image/jpeg")
            val timestamp = medJson.optLong("timestamp", System.currentTimeMillis())
            val date = medJson.optString("date", "01 Jan 2026")
            val isFavorite = medJson.optBoolean("isFavorite", false)
            val jsonSize = medJson.optLong("size", 0L)
            val realSize = if (jsonSize > 0L) jsonSize else if (targetFile.exists()) targetFile.length() else 0L
            val albumId = if (medJson.isNull("albumId")) null else medJson.optString("albumId")
            val hasThumb = thumbFile.exists() && thumbFile.length() > 0

            VaultMedia(
                id = id,
                name = name,
                type = type,
                mime = mime,
                timestamp = timestamp,
                date = date,
                isFavorite = isFavorite,
                size = realSize,
                albumId = albumId,
                hasThumbnail = hasThumb
            )
        }
    }

    private fun extractStreamToFile(
        entryStream: InputStream,
        targetFile: File,
        isEncrypted: Boolean,
        backupSecretKey: javax.crypto.spec.SecretKeySpec?,
        buf: ByteArray,
        cipherBuf: ByteArray?,
        onBytesRead: (Int) -> Unit
    ) {
        val tempTarget = File(targetFile.parentFile, "${targetFile.name}.tmp")
        try {
            targetFile.parentFile?.mkdirs()
            if (isEncrypted && backupSecretKey != null && cipherBuf != null) {
                val fileIv = ByteArray(16)
                val ivRead = entryStream.readFully(fileIv, 16)
                if (ivRead == 16) {
                    val cipher = aesCbcCipherThreadLocal.get()!!
                    cipher.init(javax.crypto.Cipher.DECRYPT_MODE, backupSecretKey, javax.crypto.spec.IvParameterSpec(fileIv))
                    FileOutputStream(tempTarget).buffered(262144).use { fos ->
                        var r: Int
                        while (entryStream.read(buf).also { r = it } != -1) {
                            val decLen = cipher.update(buf, 0, r, cipherBuf, 0)
                            if (decLen > 0) fos.write(cipherBuf, 0, decLen)
                            onBytesRead(r)
                        }
                        val finalLen = cipher.doFinal(cipherBuf, 0)
                        if (finalLen > 0) fos.write(cipherBuf, 0, finalLen)
                        fos.flush()
                    }
                } else {
                    FileOutputStream(tempTarget).buffered(262144).use { fos ->
                        if (ivRead > 0) fos.write(fileIv, 0, ivRead)
                        var r: Int
                        while (entryStream.read(buf).also { r = it } != -1) {
                            fos.write(buf, 0, r)
                            onBytesRead(r)
                        }
                        fos.flush()
                    }
                }
            } else {
                FileOutputStream(tempTarget).buffered(262144).use { fos ->
                    var r: Int
                    while (entryStream.read(buf).also { r = it } != -1) {
                        fos.write(buf, 0, r)
                        onBytesRead(r)
                    }
                    fos.flush()
                }
            }
            if (tempTarget.exists()) {
                if (targetFile.exists()) targetFile.delete()
                tempTarget.renameTo(targetFile)
            }
        } catch (ex: Exception) {
            tempTarget.delete()
            Log.e("VaultRepository", "Gagal ekstrak ${targetFile.name}: ${ex.message}")
        }
    }

    private fun extractBytesToFile(
        rawBytes: ByteArray,
        targetFile: File,
        isEncrypted: Boolean,
        backupSecretKey: javax.crypto.spec.SecretKeySpec?
    ) {
        val tempTarget = File(targetFile.parentFile, "${targetFile.name}.tmp")
        try {
            targetFile.parentFile?.mkdirs()
            FileOutputStream(tempTarget).buffered(65536).use { fos ->
                if (isEncrypted && backupSecretKey != null && rawBytes.size >= 16) {
                    val fileIv = rawBytes.copyOfRange(0, 16)
                    val cipher = aesCbcCipherThreadLocal.get()!!
                    cipher.init(javax.crypto.Cipher.DECRYPT_MODE, backupSecretKey, javax.crypto.spec.IvParameterSpec(fileIv))
                    val decrypted = cipher.doFinal(rawBytes, 16, rawBytes.size - 16)
                    if (decrypted.isNotEmpty()) {
                        fos.write(decrypted)
                    }
                } else {
                    if (rawBytes.isNotEmpty()) {
                        fos.write(rawBytes)
                    }
                }
                fos.flush()
            }
            if (tempTarget.exists()) {
                if (targetFile.exists()) targetFile.delete()
                tempTarget.renameTo(targetFile)
            }
        } catch (ex: Exception) {
            tempTarget.delete()
            Log.e("VaultRepository", "Gagal ekstrak ${targetFile.name}: ${ex.message}")
        }
    }

    private suspend fun extractChunkChannelToFile(
        chunks: Channel<StreamChunk>,
        targetFile: File,
        isEncrypted: Boolean,
        backupSecretKey: javax.crypto.spec.SecretKeySpec?
    ) {
        val tempTarget = File(targetFile.parentFile, "${targetFile.name}.tmp")
        try {
            targetFile.parentFile?.mkdirs()
            val firstChunk = chunks.receiveCatching().getOrNull()
            if (firstChunk == null) {
                FileOutputStream(tempTarget).close()
            } else if (isEncrypted && backupSecretKey != null && firstChunk.length >= 16) {
                val fileIv = firstChunk.data.copyOfRange(0, 16)
                val cipher = aesCbcCipherThreadLocal.get()!!
                cipher.init(javax.crypto.Cipher.DECRYPT_MODE, backupSecretKey, javax.crypto.spec.IvParameterSpec(fileIv))
                val cipherBuf = ByteArray(streamBufferBytes + 256)
                FileOutputStream(tempTarget).buffered(streamBufferBytes).use { fos ->
                    val firstBodyLen = firstChunk.length - 16
                    if (firstBodyLen > 0) {
                        val decFirst = cipher.update(firstChunk.data, 16, firstBodyLen)
                        if (decFirst != null && decFirst.isNotEmpty()) {
                            fos.write(decFirst)
                        }
                    }
                    for (chunk in chunks) {
                        if (chunk.length > 0) {
                            val decLen = cipher.update(chunk.data, 0, chunk.length, cipherBuf, 0)
                            if (decLen > 0) fos.write(cipherBuf, 0, decLen)
                        }
                    }
                    val finalLen = cipher.doFinal(cipherBuf, 0)
                    if (finalLen > 0) fos.write(cipherBuf, 0, finalLen)
                    fos.flush()
                }
            } else {
                FileOutputStream(tempTarget).buffered(streamBufferBytes).use { fos ->
                    if (firstChunk.length > 0) {
                        fos.write(firstChunk.data, 0, firstChunk.length)
                    }
                    for (chunk in chunks) {
                        if (chunk.length > 0) {
                            fos.write(chunk.data, 0, chunk.length)
                        }
                    }
                    fos.flush()
                }
            }
            if (tempTarget.exists()) {
                if (targetFile.exists()) targetFile.delete()
                tempTarget.renameTo(targetFile)
            }
        } catch (ex: Exception) {
            tempTarget.delete()
            if (ex is kotlinx.coroutines.CancellationException) throw ex
            Log.e("VaultRepository", "Gagal ekstrak chunk ${targetFile.name}: ${ex.message}")
        }
    }

    private fun readZipEntryBytes(zis: ZipInputStream): ByteArray {
        val baos = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var r: Int
        while (zis.read(buf).also { r = it } != -1) {
            baos.write(buf, 0, r)
        }
        return baos.toByteArray()
    }

    private suspend fun runParallelZipRestore(
        manifestText: String,
        entryNames: Iterable<String>,
        openEntryStream: (String) -> InputStream?,
        workerCount: Int,
        password: String?,
        onProgress: (Float, String) -> Unit
    ): BackupImportResult {
        val parsedManifest = when (val res = parseManifestJson(manifestText, password)) {
            is ManifestParseResult.Err -> return res.error
            is ManifestParseResult.Ok -> res.manifest
        }

        data class RestoreTask(
            val entryName: String,
            val targetFile: File,
            val isEncrypted: Boolean
        )

        val tasksToExtract = mutableListOf<RestoreTask>()
        var skippedCount = 0

        for (entryName in entryNames) {
            if (entryName == "manifest.json") continue
            when (val resolved = resolveTargetEntry(entryName, parsedManifest.mediaMap)) {
                EntryTarget.Ignore -> Unit
                EntryTarget.SkipIdentical -> skippedCount++
                is EntryTarget.Extract -> tasksToExtract.add(RestoreTask(entryName, resolved.targetFile, parsedManifest.isEncrypted))
            }
        }

        val totalTasks = tasksToExtract.size
        val completedTasks = java.util.concurrent.atomic.AtomicInteger(0)
        val totalExtractedBytes = java.util.concurrent.atomic.AtomicLong(0L)
        val lastProgressTime = java.util.concurrent.atomic.AtomicLong(0L)
        val expectedMediaBytes = parsedManifest.mediaMap.values.sumOf { it.optLong("size", 0L).coerceAtLeast(0L) }

        if (totalTasks > 0) {
            val channel = Channel<RestoreTask>(capacity = 64)

            coroutineScope {
                val workers = List(workerCount) {
                    launch(Dispatchers.IO) {
                        val buf = ByteArray(streamBufferBytes) // 512 KB buffer per worker
                        val cipherBuf = if (parsedManifest.isEncrypted) ByteArray(streamBufferBytes + 256) else null

                        for (task in channel) {
                            ensureActive()
                            val entryStream = openEntryStream(task.entryName) ?: continue
                            entryStream.use { stream ->
                                extractStreamToFile(
                                    entryStream = stream,
                                    targetFile = task.targetFile,
                                    isEncrypted = task.isEncrypted,
                                    backupSecretKey = parsedManifest.backupSecretKey,
                                    buf = buf,
                                    cipherBuf = cipherBuf,
                                    onBytesRead = { r ->
                                        val bytesNow = totalExtractedBytes.addAndGet(r.toLong())
                                        val now = System.currentTimeMillis()
                                        if (now - lastProgressTime.get() > 150) {
                                            lastProgressTime.set(now)
                                            val done = completedTasks.get()
                                            val mb = bytesNow / (1024f * 1024f)
                                            val ratio = if (expectedMediaBytes > 0L) {
                                                (bytesNow.toFloat() / expectedMediaBytes.toFloat()).coerceIn(0f, 1f)
                                            } else {
                                                (done.toFloat() / totalTasks.toFloat()).coerceIn(0f, 1f)
                                            }
                                            val progress = 0.05f + ratio * 0.85f
                                            val skipInfo = if (skippedCount > 0) " ($skippedCount dilewati)" else ""
                                            onProgress(progress, "Mengekstrak paralel $done/$totalTasks berkas (${String.format(java.util.Locale.US, "%.1f", mb)} MB)$skipInfo...")
                                        }
                                    }
                                )
                            }

                            val done = completedTasks.incrementAndGet()
                            val now = System.currentTimeMillis()
                            if (now - lastProgressTime.get() > 150 || done == totalTasks) {
                                lastProgressTime.set(now)
                                val bytesNow = totalExtractedBytes.get()
                                val mb = bytesNow / (1024f * 1024f)
                                val ratio = if (expectedMediaBytes > 0L) {
                                    (bytesNow.toFloat() / expectedMediaBytes.toFloat()).coerceIn(0f, 1f)
                                } else {
                                    (done.toFloat() / totalTasks.toFloat()).coerceIn(0f, 1f)
                                }
                                val progress = 0.05f + ratio * 0.85f
                                val skipInfo = if (skippedCount > 0) " ($skippedCount dilewati)" else ""
                                onProgress(progress, "Mengekstrak paralel $done/$totalTasks berkas (${String.format(java.util.Locale.US, "%.1f", mb)} MB)$skipInfo...")
                            }
                        }
                    }
                }

                launch {
                    for (task in tasksToExtract) {
                        channel.send(task)
                    }
                    channel.close()
                }

                workers.forEach { it.join() }
            }
        } else {
            onProgress(0.90f, "Semua berkas identik sudah ada di galeri (dilewati instan)...")
        }

        val restoredMediaList = buildRestoredMediaList(parsedManifest.rawMediaJsonArray)

        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        onProgress(0.95f, "Menyimpan data album & media...")

        val currentPinHash = vaultDao.getSetting("pin")?.value
        val currentSalt = vaultDao.getSetting("pin_salt")?.value

        vaultDao.restoreDatabaseTransaction(
            albums = parsedManifest.albums,
            mediaList = restoredMediaList,
            currentPinHash = currentPinHash,
            currentSalt = currentSalt
        )

        onProgress(1.0f, "Pemulihan selesai! ($totalTasks dipulihkan, $skippedCount dilewati)")
        return BackupImportResult.Success
    }

    // Ultra-Fast Parallel Multi-Core Restore Engine for local File (ZipFile) with Smart Deduplication
    suspend fun importBackup(
        backupFile: File,
        password: String? = null,
        onProgress: (Float, String) -> Unit
    ): BackupImportResult = withContext(Dispatchers.IO) {
        if (!backupFile.exists() || backupFile.length() == 0L) {
            return@withContext BackupImportResult.Error("Berkas cadangan tidak ditemukan atau kosong")
        }

        val zipFile = try {
            ZipFile(backupFile)
        } catch (e: Exception) {
            return@withContext BackupImportResult.Error("Berkas cadangan rusak atau format tidak didukung: ${e.message}")
        }

        try {
            coroutineContext.ensureActive()
            onProgress(0.02f, "Memeriksa format arsip cadangan...")

            val manifestEntry = zipFile.getEntry("manifest.json")
                ?: return@withContext BackupImportResult.Error("Format cadangan tidak valid (manifest.json tidak ditemukan)")

            val manifestText = zipFile.getInputStream(manifestEntry).bufferedReader(Charsets.UTF_8).use { it.readText() }
            val entryNames = mutableListOf<String>()
            val entries = zipFile.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (!entry.isDirectory) {
                    entryNames.add(entry.name)
                }
            }

            val workerCount = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
            return@withContext runParallelZipRestore(
                manifestText = manifestText,
                entryNames = entryNames,
                openEntryStream = { name -> zipFile.getEntry(name)?.let { zipFile.getInputStream(it) } },
                workerCount = workerCount,
                password = password,
                onProgress = onProgress
            )
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e("VaultRepository", "Parallel restore failed: ${e.message}", e)
            return@withContext BackupImportResult.Error("Gagal memulihkan: ${e.localizedMessage ?: "Format tidak didukung"}")
        } finally {
            try {
                zipFile.close()
            } catch (ex: Exception) {}
        }
    }

    // Direct Parallel FileChannel Restore (zero temp copy + multi-core pread) with 1-pass streaming fallback
    suspend fun importBackup(
        pfdProvider: (() -> ParcelFileDescriptor?)? = null,
        streamProvider: () -> InputStream?,
        totalBytes: Long = -1L,
        password: String? = null,
        onProgress: (Float, String) -> Unit
    ): BackupImportResult = withContext(Dispatchers.IO) {
        val tempZip = File(context.cacheDir, "restore_temp.zip")
        var shouldKeepTemp = false
        try {
            // Reuse staged tempZip only if a prior reordered-ZIP fallback left it for password entry
            if (tempZip.exists() && tempZip.length() > 0L) {
                val result = importBackup(tempZip, password, onProgress)
                if (result is BackupImportResult.PasswordRequired) {
                    shouldKeepTemp = true
                }
                return@withContext result
            }

            // Fast-path (Opsi 1): Parallel positional FileChannel ZIP reader via ParcelFileDescriptor (0 temp copy, multi-core!)
            if (pfdProvider != null) {
                val pfd = try {
                    pfdProvider()
                } catch (e: Exception) {
                    null
                }
                if (pfd != null) {
                    var channelReader: ZipChannelReader? = null
                    var openStreamError: BackupImportResult? = null
                    val autoFis = try {
                        ParcelFileDescriptor.AutoCloseInputStream(pfd)
                    } catch (e: Exception) {
                        try { pfd.close() } catch (_: Exception) {}
                        null
                    }
                    autoFis?.use { fis ->
                        try {
                            onProgress(0.02f, "Membaca indeks arsip cadangan...")
                            channelReader = ZipChannelReader.open(fis.channel)
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            Log.w("VaultRepository", "FileChannel ZIP open failed, falling back to stream: ${e.message}")
                        }

                        val reader = channelReader
                        if (reader != null) {
                            val manifestEntry = reader.getEntry("manifest.json")
                            if (manifestEntry == null) {
                                openStreamError = BackupImportResult.Error("Format cadangan tidak valid (manifest.json tidak ditemukan)")
                                return@use
                            }

                            val manifestText = reader.openEntryStream(manifestEntry).bufferedReader(Charsets.UTF_8).use { it.readText() }
                            val entryNames = reader.orderedEntries.filter { !it.isDirectory }.map { it.name }
                            val workerCount = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)

                            openStreamError = runParallelZipRestore(
                                manifestText = manifestText,
                                entryNames = entryNames,
                                openEntryStream = { name -> reader.getEntry(name)?.let { reader.openEntryStream(it) } },
                                workerCount = workerCount,
                                password = password,
                                onProgress = onProgress
                            )
                        }
                    }
                    if (openStreamError != null) {
                        return@withContext openStreamError!!
                    }
                }
            }

            onProgress(0.01f, "Memeriksa arsip cadangan...")
            val rawStream = try {
                streamProvider()
            } catch (e: Exception) {
                null
            } ?: return@withContext BackupImportResult.Error("Gagal membuka berkas cadangan")

            val countingStream = CountingInputStream(rawStream)
            var parsedManifest: ParsedManifest? = null
            var needsFallbackToFile = false
            var extractedCount = 0
            var skippedCount = 0

            ZipInputStream(BufferedInputStream(countingStream, zipStreamIoBufferBytes)).use { zis ->
                val workerCount = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
                val smallChannel = Channel<SmallStreamTask>(capacity = 6)
                var workersStarted = false
                val workers = mutableListOf<kotlinx.coroutines.Job>()

                try {
                    coroutineScope {
                        var lastProgressTime = 0L
                        val smallThresholdInt = smallEntryThresholdBytes.toInt()
                        val readChunkBuf = ByteArray(65536)

                        while (true) {
                            ensureActive()
                            val entry = zis.nextEntry ?: break
                            val entryName = entry.name
                            if (entry.isDirectory) {
                                zis.closeEntry()
                                continue
                            }

                            if (parsedManifest == null) {
                                if (entryName == "manifest.json") {
                                    val manifestBytes = readZipEntryBytes(zis)
                                    zis.closeEntry()
                                    val manifestText = String(manifestBytes, Charsets.UTF_8)
                                    val manifest = when (val res = parseManifestJson(manifestText, password)) {
                                        is ManifestParseResult.Err -> throw EarlyImportTermination(res.error)
                                        is ManifestParseResult.Ok -> res.manifest
                                    }
                                    parsedManifest = manifest
                                    onProgress(0.03f, "Mengekstrak cadangan...")

                                    workersStarted = true
                                    repeat(workerCount) {
                                        workers.add(
                                            launch(Dispatchers.IO) {
                                                for (task in smallChannel) {
                                                    ensureActive()
                                                    extractBytesToFile(
                                                        rawBytes = task.rawBytes,
                                                        targetFile = task.targetFile,
                                                        isEncrypted = task.isEncrypted,
                                                        backupSecretKey = manifest.backupSecretKey
                                                    )
                                                }
                                            }
                                        )
                                    }
                                    continue
                                } else {
                                    // External ZIP where manifest.json is not first entry -> fallback safely
                                    needsFallbackToFile = true
                                    break
                                }
                            }

                            if (entryName == "manifest.json") {
                                zis.closeEntry()
                                continue
                            }

                            val manifest = parsedManifest!!
                            when (val resolved = resolveTargetEntry(entryName, manifest.mediaMap)) {
                                EntryTarget.Ignore -> {
                                    zis.closeEntry()
                                }
                                EntryTarget.SkipIdentical -> {
                                    skippedCount++
                                    zis.closeEntry()
                                }
                                is EntryTarget.Extract -> {
                                    val initialCap = entry.size.coerceIn(65536L, smallEntryThresholdBytes).toInt()
                                    val baos = ByteArrayOutputStream(initialCap)
                                    var totalEntryRead = 0
                                    var isLargeEntry = false

                                    while (true) {
                                        val r = zis.read(readChunkBuf)
                                        if (r == -1) break
                                        baos.write(readChunkBuf, 0, r)
                                        totalEntryRead += r
                                        if (totalEntryRead > smallThresholdInt) {
                                            isLargeEntry = true
                                            break
                                        }
                                    }

                                    if (!isLargeEntry) {
                                        smallChannel.send(
                                            SmallStreamTask(
                                                targetFile = resolved.targetFile,
                                                rawBytes = baos.toByteArray(),
                                                isEncrypted = manifest.isEncrypted
                                            )
                                        )
                                    } else {
                                        val largeChannel = Channel<StreamChunk>(capacity = 6)
                                        val writerJob = launch(Dispatchers.IO) {
                                            extractChunkChannelToFile(
                                                chunks = largeChannel,
                                                targetFile = resolved.targetFile,
                                                isEncrypted = manifest.isEncrypted,
                                                backupSecretKey = manifest.backupSecretKey
                                            )
                                        }
                                        try {
                                            val prefix = baos.toByteArray()
                                            largeChannel.send(StreamChunk(prefix, prefix.size, prefix.size))
                                            val largeBuf = ByteArray(streamBufferBytes)
                                            var r: Int
                                            while (zis.read(largeBuf).also { r = it } != -1) {
                                                ensureActive()
                                                largeChannel.send(StreamChunk(largeBuf.copyOf(r), r, r))
                                                val now = System.currentTimeMillis()
                                                if (now - lastProgressTime > 150) {
                                                    lastProgressTime = now
                                                    val mb = countingStream.bytesRead / (1024f * 1024f)
                                                    val progress = if (totalBytes > 0L) {
                                                        0.03f + (countingStream.bytesRead.toFloat() / totalBytes.toFloat() * 0.90f).coerceIn(0f, 0.90f)
                                                    } else {
                                                        val approxTotal = (manifest.rawMediaJsonArray.length() * 2).coerceAtLeast(1)
                                                        0.03f + ((extractedCount + skippedCount).toFloat() / approxTotal * 0.90f).coerceIn(0f, 0.90f)
                                                    }
                                                    val skipInfo = if (skippedCount > 0) " ($skippedCount dilewati)" else ""
                                                    onProgress(progress, "Memulihkan streaming (${String.format(java.util.Locale.US, "%.1f", mb)} MB)$skipInfo...")
                                                }
                                            }
                                        } finally {
                                            largeChannel.close()
                                            writerJob.join()
                                        }
                                    }
                                    extractedCount++
                                    zis.closeEntry()
                                }
                            }

                            val now = System.currentTimeMillis()
                            if (now - lastProgressTime > 150) {
                                lastProgressTime = now
                                val mb = countingStream.bytesRead / (1024f * 1024f)
                                val manifestNow = parsedManifest
                                val progress = if (totalBytes > 0L) {
                                    0.03f + (countingStream.bytesRead.toFloat() / totalBytes.toFloat() * 0.90f).coerceIn(0f, 0.90f)
                                } else if (manifestNow != null) {
                                    val approxTotal = (manifestNow.rawMediaJsonArray.length() * 2).coerceAtLeast(1)
                                    0.03f + ((extractedCount + skippedCount).toFloat() / approxTotal * 0.90f).coerceIn(0f, 0.90f)
                                } else {
                                    0.03f
                                }
                                val skipInfo = if (skippedCount > 0) " ($skippedCount dilewati)" else ""
                                onProgress(progress, "Memulihkan streaming (${String.format(java.util.Locale.US, "%.1f", mb)} MB)$skipInfo...")
                            }
                        }

                        smallChannel.close()
                        if (workersStarted) {
                            workers.joinAll()
                        }
                    }
                } catch (early: EarlyImportTermination) {
                    smallChannel.close()
                    return@withContext early.result
                } finally {
                    smallChannel.close()
                }
            }

            if (needsFallbackToFile) {
                onProgress(0.02f, "Menyiapkan arsip cadangan (mode kompatibilitas)...")
                val fallbackStream = try {
                    streamProvider()
                } catch (e: Exception) {
                    null
                } ?: return@withContext BackupImportResult.Error("Gagal membuka ulang berkas cadangan")

                fallbackStream.use { input ->
                    FileOutputStream(tempZip).use { output ->
                        val buf = ByteArray(streamBufferBytes)
                        var read: Int
                        var written = 0L
                        var lastProg = 0L
                        while (input.read(buf).also { read = it } != -1) {
                            ensureActive()
                            output.write(buf, 0, read)
                            written += read
                            val now = System.currentTimeMillis()
                            if (now - lastProg > 200) {
                                lastProg = now
                                val mb = written / (1024f * 1024f)
                                val prog = if (totalBytes > 0L) {
                                    0.02f + (written.toFloat() / totalBytes.toFloat() * 0.25f).coerceIn(0f, 0.25f)
                                } else {
                                    0.05f
                                }
                                onProgress(prog, "Menyiapkan arsip (${String.format(java.util.Locale.US, "%.1f", mb)} MB)...")
                            }
                        }
                        output.flush()
                    }
                }

                val result = importBackup(tempZip, password, onProgress)
                if (result is BackupImportResult.PasswordRequired) {
                    shouldKeepTemp = true
                }
                return@withContext result
            }

            val manifest = parsedManifest
                ?: return@withContext BackupImportResult.Error("Format cadangan tidak valid (manifest.json tidak ditemukan)")

            val restoredMediaList = buildRestoredMediaList(manifest.rawMediaJsonArray)

            coroutineContext.ensureActive()
            onProgress(0.95f, "Menyimpan data album & media...")

            val currentPinHash = vaultDao.getSetting("pin")?.value
            val currentSalt = vaultDao.getSetting("pin_salt")?.value

            vaultDao.restoreDatabaseTransaction(
                albums = manifest.albums,
                mediaList = restoredMediaList,
                currentPinHash = currentPinHash,
                currentSalt = currentSalt
            )

            onProgress(1.0f, "Pemulihan selesai! ($extractedCount dipulihkan, $skippedCount dilewati)")
            return@withContext BackupImportResult.Success
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e("VaultRepository", "Streaming restore failed: ${e.message}", e)
            return@withContext BackupImportResult.Error("Gagal memproses berkas cadangan: ${e.localizedMessage ?: "Format tidak didukung"}")
        } finally {
            if (!shouldKeepTemp && tempZip.exists()) {
                tempZip.delete()
            }
        }
    }

    private class EarlyImportTermination(val result: BackupImportResult) : RuntimeException()

    // Overload for InputStream directly
    suspend fun importBackup(
        inputStream: InputStream,
        totalBytes: Long = -1L,
        onProgress: (Float, String) -> Unit
    ): Boolean {
        val res = importBackup(
            streamProvider = { inputStream },
            totalBytes = totalBytes,
            password = null,
            onProgress = onProgress
        )
        return res is BackupImportResult.Success
    }

    private fun InputStream.readFully(buffer: ByteArray, length: Int): Int {
        var totalRead = 0
        while (totalRead < length) {
            val read = this.read(buffer, totalRead, length - totalRead)
            if (read <= 0) break
            totalRead += read
        }
        return totalRead
    }

    fun clearDecryptedCache() {
        try {
            context.cacheDir.listFiles()?.forEach { file ->
                if (file.name.startsWith("dec_") || file.name.startsWith("restore_temp")) {
                    file.delete()
                }
            }
        } catch (e: Exception) {
            Log.e("VaultRepository", "Clean cache failed: ${e.message}")
        }
    }

    // Reset All Data
    suspend fun resetAllData() = withContext(Dispatchers.IO) {
        vaultDao.clearAllSettings()
        vaultDao.getAllMediaList().forEach { m ->
            vaultDao.deleteMediaById(m.id)
        }
        vaultDao.getAllAlbumsList().forEach { a ->
            vaultDao.deleteAlbumById(a.id)
        }
        mediaDir.deleteRecursively(); mediaDir.mkdirs()
        thumbDir.deleteRecursively(); thumbDir.mkdirs()
        context.cacheDir.listFiles()?.forEach { it.delete() }
    }

    // Export selected media to Public Gallery (MediaStore)
    suspend fun exportMediaToPublicGallery(
        mediaIds: List<String>,
        deleteFromVaultAfterExport: Boolean = false,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        var successCount = 0
        var failCount = 0

        val mediaList = mediaIds.mapNotNull { vaultDao.getMediaById(it) }
        val total = mediaList.size.coerceAtLeast(1)

        mediaList.forEachIndexed { index, media ->
            try {
                onProgress(index.toFloat() / total.toFloat(), "Menyimpan ${index + 1}/$total: ${media.name}")
                
                // Get decrypted/readable file
                val sourceFile = getMediaFile(media.id)
                if (!sourceFile.exists() || sourceFile.length() <= 0L) {
                    failCount++
                    return@forEachIndexed
                }

                val isVideo = media.type == "video"
                val isGif = media.type == "gif"
                val defaultExt = when {
                    isVideo -> ".mp4"
                    isGif -> ".gif"
                    media.mime.contains("png") -> ".png"
                    media.mime.contains("webp") -> ".webp"
                    else -> ".jpg"
                }

                var fileName = media.name.trim()
                if (fileName.isBlank()) {
                    fileName = "Media_${System.currentTimeMillis()}"
                }
                if (!fileName.contains(".")) {
                    fileName += defaultExt
                }

                val mimeType = if (media.mime.isNotBlank()) {
                    media.mime
                } else if (isVideo) {
                    "video/mp4"
                } else if (isGif) {
                    "image/gif"
                } else {
                    "image/jpeg"
                }

                val contentUri = if (isVideo) {
                    android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                } else {
                    android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                }

                val relativePath = if (isVideo) "Movies/Vault" else "Pictures/Vault"
                val values = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(android.provider.MediaStore.MediaColumns.DATE_ADDED, System.currentTimeMillis() / 1000)
                    put(android.provider.MediaStore.MediaColumns.DATE_MODIFIED, System.currentTimeMillis() / 1000)
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                        put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                        put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                }

                var savedSuccessfully = false
                var insertedUri: android.net.Uri? = null
                try {
                    insertedUri = context.contentResolver.insert(contentUri, values)
                    if (insertedUri != null) {
                        context.contentResolver.openOutputStream(insertedUri)?.use { outputStream ->
                            FileInputStream(sourceFile).use { inputStream ->
                                inputStream.copyTo(outputStream)
                            }
                            outputStream.flush()
                        }

                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                            values.clear()
                            values.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
                            context.contentResolver.update(insertedUri, values, null, null)
                        }
                        savedSuccessfully = true
                    }
                } catch (e: Exception) {
                    Log.e("VaultRepository", "MediaStore insert/write failed: ${e.message}", e)
                    if (insertedUri != null) {
                        try { context.contentResolver.delete(insertedUri, null, null) } catch (delEx: Exception) {}
                    }
                }

                // Fallback direct storage export if MediaStore ContentResolver fails
                if (!savedSuccessfully) {
                    try {
                        val publicDir = if (isVideo) {
                            android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MOVIES)
                        } else {
                            android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES)
                        }
                        val targetDir = File(publicDir, "Vault").apply { mkdirs() }
                        val targetFile = File(targetDir, fileName)
                        sourceFile.copyTo(targetFile, overwrite = true)

                        android.media.MediaScannerConnection.scanFile(
                            context,
                            arrayOf(targetFile.absolutePath),
                            arrayOf(mimeType),
                            null
                        )
                        savedSuccessfully = true
                    } catch (fallbackEx: Exception) {
                        Log.e("VaultRepository", "Direct fallback copy failed: ${fallbackEx.message}", fallbackEx)
                    }
                }

                if (savedSuccessfully) {
                    if (deleteFromVaultAfterExport) {
                        deleteMedia(media.id)
                    }
                    successCount++
                } else {
                    failCount++
                }
            } catch (e: Exception) {
                Log.e("VaultRepository", "Export to gallery failed: ${e.message}", e)
                failCount++
            }
        }

        onProgress(1f, "Selesai menyimpan $successCount berkas")
        return@withContext Pair(successCount, failCount)
    }
}
