package com.example.util

import android.content.Context
import android.util.Base64
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

object CryptoUtils {
    private const val ALGORITHM = "AES/CBC/PKCS5Padding"
    private const val KEY_ALGORITHM = "AES"
    private const val KEY_SIZE = 256
    private const val IV_SIZE = 16

    @Volatile
    private var cachedKey: SecretKeySpec? = null

    @Synchronized
    fun getOrGenerateMasterKey(context: Context): SecretKeySpec {
        cachedKey?.let { return it }

        val keyFile = File(context.filesDir, ".vault_k")
        val keyBytes: ByteArray

        if (keyFile.exists()) {
            val encoded = keyFile.readText().trim()
            keyBytes = Base64.decode(encoded, Base64.NO_WRAP)
        } else {
            val keyGen = KeyGenerator.getInstance(KEY_ALGORITHM)
            keyGen.init(KEY_SIZE, SecureRandom())
            val secretKey = keyGen.generateKey()
            keyBytes = secretKey.encoded
            keyFile.writeText(Base64.encodeToString(keyBytes, Base64.NO_WRAP))
        }

        val spec = SecretKeySpec(keyBytes, KEY_ALGORITHM)
        cachedKey = spec
        return spec
    }

    fun encryptFile(inputFile: File, outputFile: File, context: Context) {
        val secretKey = getOrGenerateMasterKey(context)
        val iv = ByteArray(IV_SIZE)
        SecureRandom().nextBytes(iv)
        val ivSpec = IvParameterSpec(iv)

        val cipher = Cipher.getInstance(ALGORITHM)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, ivSpec)

        FileOutputStream(outputFile).use { fos ->
            // Write IV at the beginning of the file
            fos.write(iv)
            CipherOutputStream(fos, cipher).use { cos ->
                FileInputStream(inputFile).use { fis ->
                    fis.copyTo(cos)
                }
            }
        }
    }

    fun decryptFile(encryptedFile: File, decryptedFile: File, context: Context) {
        val secretKey = getOrGenerateMasterKey(context)

        try {
            FileInputStream(encryptedFile).use { fis ->
                val iv = ByteArray(IV_SIZE)
                val bytesRead = fis.read(iv)
                if (bytesRead < IV_SIZE) {
                    encryptedFile.copyTo(decryptedFile, overwrite = true)
                    return
                }

                val ivSpec = IvParameterSpec(iv)
                val cipher = Cipher.getInstance(ALGORITHM)
                cipher.init(Cipher.DECRYPT_MODE, secretKey, ivSpec)

                CipherInputStream(fis, cipher).use { cis ->
                    FileOutputStream(decryptedFile).use { fos ->
                        cis.copyTo(fos)
                    }
                }
            }
        } catch (e: Exception) {
            // Fallback for plaintext / unencrypted files: copy source to decryptedFile so decFile exists and isn't retried repeatedly
            try {
                encryptedFile.copyTo(decryptedFile, overwrite = true)
            } catch (ex: Exception) {
                // Ignore fallback copy error if storage full
            }
        }
    }

    fun getDecryptedStream(encryptedFile: File, context: Context): InputStream? {
        if (!encryptedFile.exists() || encryptedFile.length() <= IV_SIZE) return null
        val secretKey = getOrGenerateMasterKey(context)

        val fis = FileInputStream(encryptedFile)
        val iv = ByteArray(IV_SIZE)
        val bytesRead = fis.read(iv)
        if (bytesRead < IV_SIZE) {
            fis.close()
            return null
        }

        val ivSpec = IvParameterSpec(iv)
        val cipher = Cipher.getInstance(ALGORITHM)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, ivSpec)

        return CipherInputStream(fis, cipher)
    }

    // Decrypt directly into target stream (e.g. ZipOutputStream during backup export)
    fun decryptToStream(encryptedFile: File, outputStream: OutputStream, context: Context) {
        if (!encryptedFile.exists()) return
        try {
            val secretKey = getOrGenerateMasterKey(context)
            FileInputStream(encryptedFile).use { fis ->
                val iv = ByteArray(IV_SIZE)
                val bytesRead = fis.read(iv)
                if (bytesRead < IV_SIZE) {
                    FileInputStream(encryptedFile).use { rawFis ->
                        rawFis.copyTo(outputStream)
                    }
                    return
                }

                val ivSpec = IvParameterSpec(iv)
                val cipher = Cipher.getInstance(ALGORITHM)
                cipher.init(Cipher.DECRYPT_MODE, secretKey, ivSpec)

                CipherInputStream(fis, cipher).use { cis ->
                    cis.copyTo(outputStream)
                }
            }
        } catch (e: Exception) {
            try {
                FileInputStream(encryptedFile).use { fis ->
                    fis.copyTo(outputStream)
                }
            } catch (ex: Exception) {
                // Ignore fallback copy error
            }
        }
    }

    // Key derivation & AES encryption for backup password protection
    fun deriveBackupKey(password: String, salt: ByteArray): SecretKeySpec {
        val spec = javax.crypto.spec.PBEKeySpec(password.toCharArray(), salt, 10000, 256)
        val skf = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = skf.generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, KEY_ALGORITHM)
    }

    fun encryptBytes(data: ByteArray, secretKey: SecretKeySpec, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(ALGORITHM)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, IvParameterSpec(iv))
        return cipher.doFinal(data)
    }

    fun decryptBytes(encryptedData: ByteArray, secretKey: SecretKeySpec, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(ALGORITHM)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, IvParameterSpec(iv))
        return cipher.doFinal(encryptedData)
    }

    fun hexToBytes(hex: String): ByteArray {
        val len = hex.length
        val data = ByteArray(len / 2)
        var i = 0
        while (i < len) {
            data[i / 2] = ((Character.digit(hex[i], 16) shl 4) + Character.digit(hex[i + 1], 16)).toByte()
            i += 2
        }
        return data
    }

    fun bytesToHex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            sb.append(String.format("%02x", b.toInt() and 0xFF))
        }
        return sb.toString()
    }
}
