@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package top.yukonga.authix.icons

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSDataReadingUncached
import platform.Foundation.NSDataWritingAtomic
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfURL
import platform.Foundation.writeToURL
import platform.zlib.MAX_WBITS
import platform.zlib.Z_NO_FLUSH
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2
import platform.zlib.z_stream
import top.yukonga.authix.platform.toByteArray
import top.yukonga.authix.platform.toNSData
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason

actual fun readZipEntries(
    data: ByteArray,
    maxEntries: Int,
    maxTotalBytes: Long,
    maxEntryBytes: Int,
): Map<String, ByteArray> {
    val eocdOffset = findEndOfCentralDirectory(data) ?: throw TransferFailure(Reason.ICON_PACK_INVALID)
    val entryCount = readU16(data, eocdOffset + 10)
    val cdSize = readU32(data, eocdOffset + 12)
    val cdOffset = readU32(data, eocdOffset + 16)
    if (entryCount > maxEntries || cdOffset < 0 || cdSize < 0 || cdOffset + cdSize > data.size) {
        throw TransferFailure(Reason.ICON_PACK_INVALID)
    }

    val entries = LinkedHashMap<String, ByteArray>()
    var totalRead = 0L
    var cursor = cdOffset.toInt()
    val cdEnd = (cdOffset + cdSize).toInt()
    var processed = 0

    while (cursor + 46 <= cdEnd && processed < entryCount) {
        if (readU32(data, cursor) != 0x02014B50L) throw TransferFailure(Reason.ICON_PACK_INVALID)
        val method = readU16(data, cursor + 10)
        val compressedSize = readU32(data, cursor + 20)
        val uncompressedSize = readU32(data, cursor + 24)
        val nameLen = readU16(data, cursor + 28)
        val extraLen = readU16(data, cursor + 30)
        val commentLen = readU16(data, cursor + 32)
        val localOffset = readU32(data, cursor + 42)
        val nextCursor = cursor + 46 + nameLen + extraLen + commentLen
        if (nextCursor > cdEnd) throw TransferFailure(Reason.ICON_PACK_INVALID)

        val rawName = data.decodeToString(cursor + 46, cursor + 46 + nameLen)
        cursor = nextCursor
        processed++

        if (rawName.endsWith('/')) continue
        val path = IconPackParser.sanitizeZipPath(rawName) ?: continue
        if (uncompressedSize > maxEntryBytes || totalRead + uncompressedSize > maxTotalBytes) {
            throw TransferFailure(Reason.ICON_PACK_INVALID)
        }
        val localPos = localOffset.toInt()
        if (localPos < 0 || localPos + 30 > data.size || readU32(data, localPos) != 0x04034B50L) {
            throw TransferFailure(Reason.ICON_PACK_INVALID)
        }
        val localNameLen = readU16(data, localPos + 26)
        val localExtraLen = readU16(data, localPos + 28)
        val payloadStart = localPos + 30 + localNameLen + localExtraLen
        val payloadEnd = payloadStart + compressedSize.toInt()
        if (payloadStart < 0 || payloadEnd < payloadStart || payloadEnd > data.size) {
            throw TransferFailure(Reason.ICON_PACK_INVALID)
        }

        val content = when (method) {
            0 -> data.copyOfRange(payloadStart, payloadEnd)
            8 -> inflateRaw(data, payloadStart, compressedSize.toInt(), maxEntryBytes)
            else -> throw TransferFailure(Reason.ICON_PACK_INVALID)
        }
        totalRead += content.size
        if (content.size > maxEntryBytes || totalRead > maxTotalBytes) {
            throw TransferFailure(Reason.ICON_PACK_INVALID)
        }
        entries[path] = content
    }
    return entries
}

private fun findEndOfCentralDirectory(data: ByteArray): Int? {
    if (data.size < 22) return null
    val minOffset = maxOf(0, data.size - 65557)
    for (i in data.size - 22 downTo minOffset) {
        if (readU32(data, i) == 0x06054B50L) return i
    }
    return null
}

private fun readU16(data: ByteArray, offset: Int): Int =
    (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)

private fun readU32(data: ByteArray, offset: Int): Long =
    (data[offset].toLong() and 0xFFL) or
        ((data[offset + 1].toLong() and 0xFFL) shl 8) or
        ((data[offset + 2].toLong() and 0xFFL) shl 16) or
        ((data[offset + 3].toLong() and 0xFFL) shl 24)

private fun inflateRaw(source: ByteArray, offset: Int, length: Int, maxOutput: Int): ByteArray = memScoped {
    val stream = alloc<z_stream>()
    if (inflateInit2(stream.ptr, -MAX_WBITS) != Z_OK) {
        throw TransferFailure(Reason.ICON_PACK_INVALID)
    }
    try {
        val chunk = ByteArray(8192)
        val out = ArrayList<Byte>()
        source.usePinned { srcPin ->
            stream.next_in = srcPin.addressOf(offset).reinterpret()
            stream.avail_in = length.toUInt()
            chunk.usePinned { dstPin ->
                while (true) {
                    stream.next_out = dstPin.addressOf(0).reinterpret()
                    stream.avail_out = chunk.size.toUInt()
                    val res = inflate(stream.ptr, Z_NO_FLUSH)
                    val produced = chunk.size - stream.avail_out.toInt()
                    if (out.size + produced > maxOutput) {
                        throw TransferFailure(Reason.ICON_PACK_INVALID)
                    }
                    for (i in 0 until produced) out.add(chunk[i])
                    if (res == Z_STREAM_END) break
                    if (res != Z_OK) throw TransferFailure(Reason.ICON_PACK_INVALID)
                }
            }
        }
        ByteArray(out.size) { out[it] }
    } finally {
        inflateEnd(stream.ptr)
    }
}

class AppleIconPackStorage(private val directory: String) : IconPackStorage {
    private val packsDir = "$directory/icon-packs"
    private val orderUrl = NSURL.fileURLWithPath("$packsDir/order.txt")
    private val legacyUrl = NSURL.fileURLWithPath("$directory/icon-pack.zip")

    private fun packUrl(id: String): NSURL = NSURL.fileURLWithPath("$packsDir/${packStorageKey(id)}.zip")

    private fun ensureDir() {
        val manager = NSFileManager.defaultManager
        if (!manager.fileExistsAtPath(packsDir)) {
            manager.createDirectoryAtPath(packsDir, withIntermediateDirectories = true, attributes = null, error = null)
        }
    }

    private fun readZip(url: NSURL): ByteArray? {
        val data = NSData.dataWithContentsOfURL(url, NSDataReadingUncached, null) ?: return null
        if (data.length == 0uL || data.length > IconPackParser.MAX_PACK_BYTES.toULong()) return null
        return data.toByteArray()
    }

    private fun writeOrder(orderedIds: List<String>) {
        if (orderedIds.isEmpty()) {
            orderUrl.path?.let { NSFileManager.defaultManager.removeItemAtPath(it, null) }
            return
        }
        ensureDir()
        val bytes = orderedIds.joinToString("\n") { packStorageKey(it) }.encodeToByteArray()
        if (!bytes.toNSData().writeToURL(orderUrl, NSDataWritingAtomic, null)) {
            throw TransferFailure(Reason.FILE_WRITE_DENIED)
        }
    }

    override suspend fun loadAll(): List<ByteArray> = withContext(Dispatchers.IO) {
        val manager = NSFileManager.defaultManager
        val result = ArrayList<ByteArray>()
        val seenKeys = HashSet<String>()

        if (manager.fileExistsAtPath(packsDir)) {
            val orderedKeys = NSData.dataWithContentsOfURL(orderUrl, NSDataReadingUncached, null)
                ?.toByteArray()
                ?.decodeToString()
                ?.lines()
                ?.map(String::trim)
                ?.filter(String::isNotEmpty)
                .orEmpty()
            for (key in orderedKeys) {
                if (!seenKeys.add(key)) continue
                readZip(NSURL.fileURLWithPath("$packsDir/$key.zip"))?.let(result::add)
            }
            val names = (manager.contentsOfDirectoryAtPath(packsDir, null) as? List<*>)
                ?.filterIsInstance<String>()
                ?.filter { it.endsWith(".zip") }
                ?.sorted()
                .orEmpty()
            for (name in names) {
                val key = name.removeSuffix(".zip")
                if (!seenKeys.add(key)) continue
                readZip(NSURL.fileURLWithPath("$packsDir/$name"))?.let(result::add)
            }
        }

        if (result.isEmpty()) {
            readZip(legacyUrl)?.let { legacyBytes ->
                try {
                    val parsed = IconPackParser.parse(readZipEntries(legacyBytes))
                    ensureDir()
                    legacyBytes.toNSData().writeToURL(packUrl(parsed.metadata.uuid), NSDataWritingAtomic, null)
                    writeOrder(listOf(parsed.metadata.uuid))
                    legacyUrl.path?.let { manager.removeItemAtPath(it, null) }
                } catch (_: Exception) {
                    // Best-effort migration.
                }
                result.add(legacyBytes)
            }
        }
        result
    }

    override suspend fun save(id: String, data: ByteArray, orderedIds: List<String>) = withContext(Dispatchers.IO) {
        ensureDir()
        if (!data.toNSData().writeToURL(packUrl(id), NSDataWritingAtomic, null)) {
            throw TransferFailure(Reason.FILE_WRITE_DENIED)
        }
        writeOrder(orderedIds)
        legacyUrl.path?.let { NSFileManager.defaultManager.removeItemAtPath(it, null) }
        Unit
    }

    override suspend fun saveOrder(orderedIds: List<String>) = withContext(Dispatchers.IO) {
        writeOrder(orderedIds)
    }

    override suspend fun remove(id: String, orderedIds: List<String>) = withContext(Dispatchers.IO) {
        packUrl(id).path?.let { NSFileManager.defaultManager.removeItemAtPath(it, null) }
        writeOrder(orderedIds)
        if (orderedIds.isEmpty()) {
            legacyUrl.path?.let { NSFileManager.defaultManager.removeItemAtPath(it, null) }
        }
        Unit
    }
}
