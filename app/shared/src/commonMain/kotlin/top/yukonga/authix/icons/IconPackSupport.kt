package top.yukonga.authix.icons

import androidx.compose.ui.graphics.ImageBitmap

interface IconPackStorage {
    suspend fun loadAll(): List<ByteArray>
    suspend fun save(id: String, data: ByteArray, orderedIds: List<String>)
    suspend fun saveOrder(orderedIds: List<String>)
    suspend fun remove(id: String, orderedIds: List<String>)
}

object NoopIconPackStorage : IconPackStorage {
    override suspend fun loadAll(): List<ByteArray> = emptyList()
    override suspend fun save(id: String, data: ByteArray, orderedIds: List<String>) = Unit
    override suspend fun saveOrder(orderedIds: List<String>) = Unit
    override suspend fun remove(id: String, orderedIds: List<String>) = Unit
}

internal fun packStorageKey(uuid: String): String {
    val clean = buildString(uuid.length.coerceAtMost(64)) {
        for (ch in uuid) {
            if (length >= 64) break
            append(if (ch.isLetterOrDigit() || ch == '-' || ch == '_') ch else '_')
        }
    }.trim('_')
    var hash = 2166136261u
    for (ch in uuid) {
        hash = (hash xor ch.code.toUInt()) * 16777619u
    }
    val suffix = hash.toString(16).padStart(8, '0')
    return if (clean.isEmpty()) "pack-$suffix" else "$clean-$suffix"
}

expect fun readZipEntries(
    data: ByteArray,
    maxEntries: Int = IconPackParser.MAX_ENTRIES,
    maxTotalBytes: Long = IconPackParser.MAX_UNCOMPRESSED_BYTES,
    maxEntryBytes: Int = IconPackParser.MAX_ICON_BYTES,
): Map<String, ByteArray>

expect fun decodeIconBitmap(bytes: ByteArray, isSvg: Boolean, sizePx: Int): ImageBitmap?
