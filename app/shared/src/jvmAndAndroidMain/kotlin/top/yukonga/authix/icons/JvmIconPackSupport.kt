package top.yukonga.authix.icons

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

actual fun readZipEntries(
    data: ByteArray,
    maxEntries: Int,
    maxTotalBytes: Long,
    maxEntryBytes: Int,
): Map<String, ByteArray> {
    if (data.size < 4 || data[0] != 0x50.toByte() || data[1] != 0x4B.toByte()) {
        throw TransferFailure(Reason.ICON_PACK_INVALID)
    }
    val entries = LinkedHashMap<String, ByteArray>()
    var totalRead = 0L
    var count = 0
    val buffer = ByteArray(8192)
    try {
        ZipInputStream(ByteArrayInputStream(data)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                try {
                    if (entry.isDirectory) continue
                    count++
                    if (count > maxEntries) throw TransferFailure(Reason.ICON_PACK_INVALID)
                    val path = IconPackParser.sanitizeZipPath(entry.name) ?: continue
                    val out = ByteArrayOutputStream()
                    var entryRead = 0
                    while (true) {
                        val n = zip.read(buffer)
                        if (n <= 0) break
                        entryRead += n
                        totalRead += n
                        if (entryRead > maxEntryBytes || totalRead > maxTotalBytes) {
                            throw TransferFailure(Reason.ICON_PACK_INVALID)
                        }
                        out.write(buffer, 0, n)
                    }
                    entries[path] = out.toByteArray()
                } finally {
                    zip.closeEntry()
                }
            }
        }
    } catch (failure: TransferFailure) {
        throw failure
    } catch (_: Exception) {
        throw TransferFailure(Reason.ICON_PACK_INVALID)
    }
    return entries
}

class FileIconPackStorage(private val directory: File) : IconPackStorage {
    private val packsDir = File(directory, "icon-packs")
    private val orderFile = File(packsDir, "order.txt")
    private val legacyFile = File(directory, "icon-pack.zip")

    private fun packFile(id: String): File = File(packsDir, "${packStorageKey(id)}.zip")

    private fun readZipFile(file: File): ByteArray? {
        if (!file.isFile) return null
        val size = file.length()
        if (size <= 0L || size > IconPackParser.MAX_PACK_BYTES) return null
        return try {
            file.readBytes()
        } catch (_: Exception) {
            null
        }
    }

    private fun writeAtomic(target: File, data: ByteArray) {
        target.parentFile?.mkdirs()
        val staged = File(target.parentFile, "${target.name}.tmp")
        FileOutputStream(staged).use { out ->
            out.write(data)
            out.fd.sync()
        }
        if (!staged.renameTo(target)) {
            target.delete()
            if (!staged.renameTo(target)) {
                staged.delete()
                throw TransferFailure(Reason.FILE_WRITE_DENIED)
            }
        }
    }

    private fun writeOrder(orderedIds: List<String>) {
        if (orderedIds.isEmpty()) {
            orderFile.delete()
            return
        }
        val content = orderedIds.joinToString("\n") { packStorageKey(it) }.encodeToByteArray()
        writeAtomic(orderFile, content)
    }

    override suspend fun loadAll(): List<ByteArray> = withContext(Dispatchers.IO) {
        val result = ArrayList<ByteArray>()
        val seenKeys = HashSet<String>()

        if (packsDir.isDirectory) {
            val orderedKeys = if (orderFile.isFile) {
                try {
                    orderFile.readLines().map(String::trim).filter(String::isNotEmpty)
                } catch (_: Exception) {
                    emptyList()
                }
            } else {
                emptyList()
            }

            for (key in orderedKeys) {
                if (!seenKeys.add(key)) continue
                readZipFile(File(packsDir, "$key.zip"))?.let(result::add)
            }
            val remaining = packsDir.listFiles { file -> file.isFile && file.name.endsWith(".zip") }
                ?.sortedBy { it.name }
                .orEmpty()
            for (file in remaining) {
                val key = file.name.removeSuffix(".zip")
                if (!seenKeys.add(key)) continue
                readZipFile(file)?.let(result::add)
            }
        }

        if (result.isEmpty() && legacyFile.isFile) {
            readZipFile(legacyFile)?.let { legacyBytes ->
                try {
                    val parsed = IconPackParser.parse(readZipEntries(legacyBytes))
                    writeAtomic(packFile(parsed.metadata.uuid), legacyBytes)
                    writeOrder(listOf(parsed.metadata.uuid))
                    legacyFile.delete()
                } catch (_: Exception) {
                    // Best-effort migration; still return bytes for caller handling.
                }
                result.add(legacyBytes)
            }
        }
        result
    }

    override suspend fun save(id: String, data: ByteArray, orderedIds: List<String>) = withContext(Dispatchers.IO) {
        writeAtomic(packFile(id), data)
        writeOrder(orderedIds)
        legacyFile.delete()
        Unit
    }

    override suspend fun saveOrder(orderedIds: List<String>) = withContext(Dispatchers.IO) {
        writeOrder(orderedIds)
    }

    override suspend fun remove(id: String, orderedIds: List<String>) = withContext(Dispatchers.IO) {
        packFile(id).delete()
        writeOrder(orderedIds)
        if (orderedIds.isEmpty()) legacyFile.delete()
        Unit
    }
}
