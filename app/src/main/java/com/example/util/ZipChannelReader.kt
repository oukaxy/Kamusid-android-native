package com.example.util

import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.zip.CRC32
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import java.util.zip.ZipException

/**
 * Thread-safe, zero-copy-staging parallel ZIP reader backed by a seekable [FileChannel].
 *
 * Uses positional [FileChannel.read] (`pread`) so multiple worker coroutines can read and
 * decompress/decrypt distinct entries concurrently without seeking conflicts and without
 * copying multi-gigabyte `content://` archives to a temporary cache file.
 * Supports both ZIP32 and ZIP64 (archives & offsets > 4 GB).
 */
class ZipChannelReader private constructor(
    private val channel: FileChannel,
    val entries: Map<String, EntryInfo>,
    val orderedEntries: List<EntryInfo>
) {
    data class EntryInfo(
        val name: String,
        val method: Int,
        val crc32: Long,
        val compressedSize: Long,
        val uncompressedSize: Long,
        val localHeaderOffset: Long,
        val isDirectory: Boolean
    )

    companion object {
        private const val SIG_LFH = 0x04034b50
        private const val SIG_CDH = 0x02014b50
        private const val SIG_EOCD = 0x06054b50
        private const val SIG_ZIP64_EOCD = 0x06064b50
        private const val SIG_ZIP64_LOCATOR = 0x07064b50

        private const val METHOD_STORED = 0
        private const val METHOD_DEFLATED = 8
        private const val FLAG_UTF8 = 0x0800
        private const val ZIP64_MAGIC_U32 = 0xFFFFFFFFL
        private const val ZIP64_MAGIC_U16 = 0xFFFF

        fun open(channel: FileChannel): ZipChannelReader {
            val fileSize = channel.size()
            if (fileSize < 22L) {
                throw ZipException("File too small to be a valid ZIP archive ($fileSize bytes)")
            }

            val tailLen = minOf(fileSize, 65_557L).toInt()
            val tailOffset = fileSize - tailLen
            val tailBytes = readBytesAt(channel, tailOffset, tailLen)
            val tailBuf = ByteBuffer.wrap(tailBytes).order(ByteOrder.LITTLE_ENDIAN)

            var eocdLocalPos = -1
            for (i in tailLen - 22 downTo 0) {
                if (tailBuf.getInt(i) == SIG_EOCD) {
                    val commentLen = tailBuf.getShort(i + 20).toInt() and 0xFFFF
                    if (i + 22 + commentLen == tailLen) {
                        eocdLocalPos = i
                        break
                    }
                }
            }
            if (eocdLocalPos == -1) {
                throw ZipException("End of Central Directory not found")
            }

            val diskNum = tailBuf.getShort(eocdLocalPos + 4).toInt() and 0xFFFF
            val cdDiskNum = tailBuf.getShort(eocdLocalPos + 6).toInt() and 0xFFFF
            if ((diskNum != 0 && diskNum != ZIP64_MAGIC_U16) || (cdDiskNum != 0 && cdDiskNum != ZIP64_MAGIC_U16)) {
                throw ZipException("Split/multi-disk ZIP archives are not supported")
            }

            val totalEntries16 = tailBuf.getShort(eocdLocalPos + 10).toInt() and 0xFFFF
            val cdSize32 = tailBuf.getInt(eocdLocalPos + 12).toLong() and 0xFFFFFFFFL
            val cdOffset32 = tailBuf.getInt(eocdLocalPos + 16).toLong() and 0xFFFFFFFFL

            val cdSize: Long
            val cdOffset: Long

            if (cdSize32 == ZIP64_MAGIC_U32 || cdOffset32 == ZIP64_MAGIC_U32 || totalEntries16 == ZIP64_MAGIC_U16) {
                val eocdFileOffset = tailOffset + eocdLocalPos
                val locatorOffset = eocdFileOffset - 20L
                if (locatorOffset < 0L) {
                    throw ZipException("Missing ZIP64 EOCD locator")
                }
                val locBuf = ByteBuffer.wrap(readBytesAt(channel, locatorOffset, 20)).order(ByteOrder.LITTLE_ENDIAN)
                if (locBuf.getInt(0) != SIG_ZIP64_LOCATOR) {
                    throw ZipException("Invalid ZIP64 EOCD locator signature")
                }
                val zip64EocdOffset = locBuf.getLong(8)
                if (zip64EocdOffset < 0L || zip64EocdOffset + 56L > fileSize) {
                    throw ZipException("Invalid ZIP64 EOCD offset: $zip64EocdOffset")
                }
                val z64Buf = ByteBuffer.wrap(readBytesAt(channel, zip64EocdOffset, 56)).order(ByteOrder.LITTLE_ENDIAN)
                if (z64Buf.getInt(0) != SIG_ZIP64_EOCD) {
                    throw ZipException("Invalid ZIP64 EOCD signature")
                }
                cdSize = z64Buf.getLong(40)
                cdOffset = z64Buf.getLong(48)
            } else {
                cdSize = cdSize32
                cdOffset = cdOffset32
            }

            if (cdOffset < 0L || cdSize < 0L || cdOffset + cdSize > fileSize) {
                throw ZipException("Invalid Central Directory bounds: offset=$cdOffset size=$cdSize fileSize=$fileSize")
            }
            if (cdSize > 64L * 1024L * 1024L) {
                throw ZipException("Central Directory unexpectedly large ($cdSize bytes)")
            }

            val cdBytes = readBytesAt(channel, cdOffset, cdSize.toInt())
            val cdBuf = ByteBuffer.wrap(cdBytes).order(ByteOrder.LITTLE_ENDIAN)

            val entriesMap = LinkedHashMap<String, EntryInfo>()
            val orderedList = ArrayList<EntryInfo>()
            var pos = 0

            while (pos + 46 <= cdBytes.size) {
                val sig = cdBuf.getInt(pos)
                if (sig != SIG_CDH) {
                    throw ZipException("Invalid Central Directory header signature at $pos")
                }

                val flags = cdBuf.getShort(pos + 8).toInt() and 0xFFFF
                val method = cdBuf.getShort(pos + 10).toInt() and 0xFFFF
                val crc32 = cdBuf.getInt(pos + 16).toLong() and 0xFFFFFFFFL
                val compSize32 = cdBuf.getInt(pos + 20).toLong() and 0xFFFFFFFFL
                val uncompSize32 = cdBuf.getInt(pos + 24).toLong() and 0xFFFFFFFFL
                val nameLen = cdBuf.getShort(pos + 28).toInt() and 0xFFFF
                val extraLen = cdBuf.getShort(pos + 30).toInt() and 0xFFFF
                val commentLen = cdBuf.getShort(pos + 32).toInt() and 0xFFFF
                val diskStart = cdBuf.getShort(pos + 34).toInt() and 0xFFFF
                val localOffset32 = cdBuf.getInt(pos + 42).toLong() and 0xFFFFFFFFL

                val nextPos = pos + 46 + nameLen + extraLen + commentLen
                if (nextPos > cdBytes.size) {
                    throw ZipException("Truncated Central Directory entry at $pos")
                }

                val charset = if ((flags and FLAG_UTF8) != 0) Charsets.UTF_8 else Charsets.UTF_8
                val name = String(cdBytes, pos + 46, nameLen, charset)

                var compSize = compSize32
                var uncompSize = uncompSize32
                var localOffset = localOffset32

                if (uncompSize32 == ZIP64_MAGIC_U32 ||
                    compSize32 == ZIP64_MAGIC_U32 ||
                    localOffset32 == ZIP64_MAGIC_U32 ||
                    diskStart == ZIP64_MAGIC_U16
                ) {
                    var ep = pos + 46 + nameLen
                    val extraEnd = ep + extraLen
                    while (ep + 4 <= extraEnd) {
                        val tag = cdBuf.getShort(ep).toInt() and 0xFFFF
                        val dataSize = cdBuf.getShort(ep + 2).toInt() and 0xFFFF
                        ep += 4
                        if (ep + dataSize > extraEnd) break
                        if (tag == 0x0001) {
                            var fieldPos = ep
                            if (uncompSize32 == ZIP64_MAGIC_U32 && fieldPos + 8 <= ep + dataSize) {
                                uncompSize = cdBuf.getLong(fieldPos)
                                fieldPos += 8
                            }
                            if (compSize32 == ZIP64_MAGIC_U32 && fieldPos + 8 <= ep + dataSize) {
                                compSize = cdBuf.getLong(fieldPos)
                                fieldPos += 8
                            }
                            if (localOffset32 == ZIP64_MAGIC_U32 && fieldPos + 8 <= ep + dataSize) {
                                localOffset = cdBuf.getLong(fieldPos)
                            }
                            break
                        }
                        ep += dataSize
                    }
                }

                if (method != METHOD_STORED && method != METHOD_DEFLATED) {
                    throw ZipException("Unsupported ZIP compression method $method for entry $name")
                }

                val info = EntryInfo(
                    name = name,
                    method = method,
                    crc32 = crc32,
                    compressedSize = compSize,
                    uncompressedSize = uncompSize,
                    localHeaderOffset = localOffset,
                    isDirectory = name.endsWith("/")
                )
                entriesMap[name] = info
                orderedList.add(info)
                pos = nextPos
            }

            return ZipChannelReader(channel, entriesMap, orderedList)
        }

        private fun readBytesAt(channel: FileChannel, offset: Long, length: Int): ByteArray {
            val out = ByteArray(length)
            val buf = ByteBuffer.wrap(out)
            var pos = offset
            while (buf.hasRemaining()) {
                val n = channel.read(buf, pos)
                if (n <= 0) {
                    throw IOException("Unexpected EOF reading ZIP metadata at $pos")
                }
                pos += n
            }
            return out
        }
    }

    fun getEntry(name: String): EntryInfo? = entries[name]

    /**
     * Opens a thread-safe, independent [InputStream] for [entry].
     * Each caller can invoke this concurrently from multiple worker threads.
     */
    fun openEntryStream(entry: EntryInfo): InputStream {
        val lfhBytes = readBytesAt(channel, entry.localHeaderOffset, 30)
        val lfhBuf = ByteBuffer.wrap(lfhBytes).order(ByteOrder.LITTLE_ENDIAN)
        if (lfhBuf.getInt(0) != SIG_LFH) {
            throw ZipException("Invalid Local File Header signature for ${entry.name}")
        }
        val nameLen = lfhBuf.getShort(26).toInt() and 0xFFFF
        val extraLen = lfhBuf.getShort(28).toInt() and 0xFFFF
        val dataOffset = entry.localHeaderOffset + 30L + nameLen + extraLen

        val isDeflated = entry.method == METHOD_DEFLATED
        val sliceStream = ChannelSliceInputStream(
            channel = channel,
            startOffset = dataOffset,
            length = entry.compressedSize,
            appendDummyByte = isDeflated
        )
        return when (entry.method) {
            METHOD_STORED -> CrcVerifyingInputStream(sliceStream, entry.crc32, entry.uncompressedSize)
            METHOD_DEFLATED -> {
                val inflater = Inflater(true)
                val infStream = object : InflaterInputStream(sliceStream, inflater, 262_144) {
                    override fun close() {
                        try {
                            super.close()
                        } finally {
                            inflater.end()
                        }
                    }
                }
                CrcVerifyingInputStream(infStream, entry.crc32, entry.uncompressedSize)
            }
            else -> throw ZipException("Unsupported compression method: ${entry.method}")
        }
    }

    private class ChannelSliceInputStream(
        private val channel: FileChannel,
        private val startOffset: Long,
        private val length: Long,
        private val appendDummyByte: Boolean = false
    ) : InputStream() {
        private var readPos = 0L
        private var dummyEmitted = false
        private val singleByte = ByteArray(1)

        override fun read(): Int {
            val n = read(singleByte, 0, 1)
            return if (n <= 0) -1 else (singleByte[0].toInt() and 0xFF)
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            val remaining = length - readPos
            if (remaining <= 0L) {
                if (appendDummyByte && !dummyEmitted) {
                    dummyEmitted = true
                    b[off] = 0
                    return 1
                }
                return -1
            }

            val toRead = minOf(len.toLong(), remaining).toInt()
            val buf = ByteBuffer.wrap(b, off, toRead)
            val n = channel.read(buf, startOffset + readPos)
            if (n > 0) {
                readPos += n
            }
            return n
        }
    }

    private class CrcVerifyingInputStream(
        private val delegate: InputStream,
        private val expectedCrc: Long,
        private val expectedSize: Long
    ) : InputStream() {
        private val crc = CRC32()
        private var totalRead = 0L
        private var verified = false
        private val singleByte = ByteArray(1)

        override fun read(): Int {
            val b = delegate.read()
            if (b == -1) {
                verifyAtEof()
                return -1
            }
            singleByte[0] = b.toByte()
            crc.update(singleByte, 0, 1)
            totalRead++
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = delegate.read(b, off, len)
            if (n == -1) {
                verifyAtEof()
                return -1
            }
            if (n > 0) {
                crc.update(b, off, n)
                totalRead += n
            }
            return n
        }

        private fun verifyAtEof() {
            if (verified) return
            verified = true
            if (expectedSize >= 0L && totalRead != expectedSize) {
                throw ZipException("ZIP entry size mismatch: expected=$expectedSize actual=$totalRead")
            }
            if (crc.value != expectedCrc) {
                throw ZipException("ZIP entry CRC32 mismatch: expected=$expectedCrc actual=${crc.value}")
            }
        }

        override fun close() {
            delegate.close()
        }
    }
}
