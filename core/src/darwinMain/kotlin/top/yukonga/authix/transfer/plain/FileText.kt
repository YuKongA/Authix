@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package top.yukonga.authix.transfer.plain

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import platform.zlib.ZLIB_VERSION
import platform.zlib.Z_NO_FLUSH
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.crc32
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2_
import platform.zlib.z_stream
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason

internal actual fun decodeAccountText(data: ByteArray): String = try {
    val text = when {
        data.size >= 4 && data.int(0) == LOCSIG -> OnePasswordArchive(data).read()
        data.size >= 2 && data.word(0) == 0xfeff -> decodeUtf16(data, littleEndian = true, start = 2)
        data.size >= 2 && data.word(0) == 0xfffe -> decodeUtf16(data, littleEndian = false, start = 2)
        else -> decodePlainText(data)
    }
    if ('\u0000' in text) invalidFile()
    text
} catch (_: CharacterCodingException) {
    invalidFile()
} catch (_: IllegalArgumentException) {
    invalidFile()
}

private fun ByteArray.hasUtf8Bom() = size >= 3 && word(0) == 0xbbef && this[2] == 0xbf.toByte()

private fun decodePlainText(data: ByteArray): String {
    if (data.hasUtf8Bom()) return decodeUtf8(data, 3)
    var little = 0
    var big = 0
    for (i in 0 until minOf(data.size - 1, 128) step 2) {
        val a = data[i].toInt()
        val b = data[i + 1].toInt()
        little = if (a in 9..126 && b == 0) little + 1 else 0
        big = if (b in 9..126 && a == 0) big + 1 else 0
        if (little == 3) return decodeUtf16(data, littleEndian = true)
        if (big == 3) return decodeUtf16(data, littleEndian = false)
    }
    return decodeUtf8(data, 0)
}

private fun decodeUtf8(data: ByteArray, start: Int): String =
    data.decodeToString(startIndex = start, endIndex = data.size, throwOnInvalidSequence = true)

private fun decodeUtf16(data: ByteArray, littleEndian: Boolean, start: Int = 0): String {
    val length = data.size - start
    if (length < 0 || length % 2 != 0) invalidFile()
    val chars = CharArray(length / 2)
    try {
        var i = 0
        var offset = start
        while (offset < data.size) {
            val lo = data[offset].toInt() and 0xff
            val hi = data[offset + 1].toInt() and 0xff
            val codeUnit = if (littleEndian) lo or (hi shl 8) else (lo shl 8) or hi
            chars[i++] = codeUnit.toChar()
            offset += 2
        }
        // Reject unpaired surrogates strictly, matching JVM CharsetDecoder.
        var idx = 0
        while (idx < chars.size) {
            val c = chars[idx]
            if (c.isHighSurrogate()) {
                if (idx + 1 >= chars.size || !chars[idx + 1].isLowSurrogate()) invalidFile()
                idx += 2
            } else if (c.isLowSurrogate()) {
                invalidFile()
            } else {
                idx++
            }
        }
        return chars.concatToString()
    } finally {
        chars.fill('\u0000')
    }
}

private fun ByteArray.word(offset: Int): Int {
    if (offset !in 0..size - 2) invalidFile()
    return (this[offset].toInt() and 0xff) or ((this[offset + 1].toInt() and 0xff) shl 8)
}

private fun ByteArray.int(offset: Int): Int = word(offset) or (word(offset + 2) shl 16)

private const val LOCSIG = 0x04034b50
private const val EXTSIG = 0x08074b50
private const val CENSIG = 0x02014b50
private const val ENDSIG = 0x06054b50
private const val LOCHDR = 30
private const val EXTHDR = 16
private const val CENHDR = 46
private const val ENDHDR = 22
private const val LOCFLG = 6
private const val LOCHOW = 8
private const val LOCNAM = 26
private const val LOCEXT = 28
private const val CENFLG = 8
private const val CENHOW = 10
private const val CENCRC = 16
private const val CENSIZ = 20
private const val CENLEN = 24
private const val CENNAM = 28
private const val CENEXT = 30
private const val CENCOM = 32
private const val CENDSK = 34
private const val CENOFF = 42
private const val ENDSUB = 8
private const val ENDTOT = 10
private const val ENDSIZ = 12
private const val ENDOFF = 16
private const val ENDCOM = 20
private const val METHOD_STORED = 0
private const val METHOD_DEFLATED = 8
private const val ENCRYPTION_FLAGS = 0x2041
private const val DATA_DESCRIPTOR = 8
private const val EXPORT_DATA = "export.data"
private const val EXPORT_ATTRIBUTES = "export.attributes"
private val accountTree = Regex("""^\s*\{\s*"accounts"\s*:\s*\[""")

/** Single-disk 1PUX reader with full central directory & CRC verification using Darwin zlib. */
private class OnePasswordArchive(private val data: ByteArray) {
    fun read(): String {
        checkEncryption(data.word(LOCFLG))
        val last = data.size - ENDHDR
        val end = (last downTo maxOf(0, last - 0xffff)).firstOrNull {
            data.int(it) == ENDSIG && it + data.word(it + ENDCOM) == last
        } ?: invalidFile()
        val directory = data.int(end + ENDOFF)
        if (directory !in 0..end || data.int(end + ENDSIZ) != end - directory) invalidFile()
        val headers = index(directory, end)
        val names = mutableSetOf<String>()
        var payload: ByteArray? = null
        try {
            var local = 0
            while (local < directory) {
                val header = headers.remove(local) ?: invalidFile()
                val nameLen = data.word(local + LOCNAM)
                val extraLen = data.word(local + LOCEXT)
                val nameStart = local + LOCHDR
                val dataStart = nameStart + nameLen + extraLen
                if (dataStart > directory) invalidFile()
                val name = data.decodeToString(nameStart, nameStart + nameLen, throwOnInvalidSequence = true)
                if (!names.add(name) || !validName(name)) invalidFile()
                val compressedSize = data.int(header + CENSIZ)
                val uncompressedSize = data.int(header + CENLEN)
                val expectedCrc = data.int(header + CENCRC)
                val method = data.word(header + CENHOW)
                if (compressedSize < 0 || dataStart + compressedSize > directory) invalidFile()
                val expanded = extract(dataStart, compressedSize, uncompressedSize, method)
                try {
                    if (computeCrc32(expanded) != expectedCrc) invalidFile()
                    if (name == EXPORT_DATA) {
                        payload = expanded.copyOf()
                    }
                } finally {
                    expanded.fill(0)
                }
                local = nextOffset(local, compressedSize)
            }
            if (local != directory || headers.isNotEmpty() || EXPORT_ATTRIBUTES !in names) invalidFile()
            val bytes = payload ?: invalidFile()
            val json = decodeUtf8(bytes, if (bytes.hasUtf8Bom()) 3 else 0)
            if (!accountTree.containsMatchIn(json)) invalidFile()
            return json
        } finally {
            payload?.fill(0)
        }
    }

    private fun extract(start: Int, compressedSize: Int, uncompressedSize: Int, method: Int): ByteArray = when (method) {
        METHOD_STORED -> {
            if (compressedSize != uncompressedSize) invalidFile()
            data.copyOfRange(start, start + compressedSize)
        }
        METHOD_DEFLATED -> inflateRaw(start, compressedSize, uncompressedSize)
        else -> invalidFile()
    }

    private fun inflateRaw(start: Int, compressedSize: Int, uncompressedSize: Int): ByteArray {
        val out = ByteArray(uncompressedSize)
        var done = false
        try {
            memScoped {
                val stream = alloc<z_stream>()
                // Negative windowBits (-15) selects raw DEFLATE without zlib/gzip headers.
                if (inflateInit2_(stream.ptr, -15, ZLIB_VERSION, sizeOf<z_stream>().toInt()) != Z_OK) invalidFile()
                try {
                    if (compressedSize == 0 && uncompressedSize == 0) {
                        done = true
                        return out
                    }
                    data.usePinned { inPin ->
                        out.usePinned { outPin ->
                            stream.next_in = if (compressedSize > 0) inPin.addressOf(start).reinterpret() else null
                            stream.avail_in = compressedSize.toUInt()
                            stream.next_out = if (uncompressedSize > 0) outPin.addressOf(0).reinterpret() else null
                            stream.avail_out = uncompressedSize.toUInt()
                            val status = inflate(stream.ptr, Z_NO_FLUSH)
                            if (status != Z_STREAM_END || stream.total_out.toInt() != uncompressedSize || stream.avail_in != 0u) {
                                invalidFile()
                            }
                        }
                    }
                } finally {
                    inflateEnd(stream.ptr)
                }
            }
            done = true
            return out
        } finally {
            if (!done) out.fill(0)
        }
    }

    private fun computeCrc32(bytes: ByteArray): Int {
        if (bytes.isEmpty()) return 0
        return bytes.usePinned { pin ->
            crc32(0u, pin.addressOf(0).reinterpret(), bytes.size.toUInt()).toInt()
        }
    }

    private fun index(directory: Int, end: Int): MutableMap<Int, Int> {
        val count = data.word(end + ENDTOT)
        if (data.int(end + 4) != 0 || data.word(end + ENDSUB) != count) invalidFile()
        val headers = mutableMapOf<Int, Int>()
        var header = directory
        var remaining = AccountFiles.MAX_BYTES
        repeat(count) {
            if (header > end - CENHDR || data.int(header) != CENSIG) invalidFile()
            val local = data.int(header + CENOFF)
            if (local !in 0..directory - LOCHDR || data.int(local) != LOCSIG) invalidFile()
            if (headers.put(local, header) != null || data.word(header + CENDSK) != 0) invalidFile()
            val flags = data.word(header + CENFLG)
            val localFlags = data.word(local + LOCFLG)
            checkEncryption(flags or localFlags)
            if (flags != localFlags || data.word(header + CENHOW) != data.word(local + LOCHOW)) invalidFile()
            val size = data.int(header + CENLEN)
            if (size !in 0..remaining) throw TransferFailure(Reason.FILE_SIZE_LIMIT)
            remaining -= size
            val length = data.word(header + CENNAM)
            if (length != data.word(local + LOCNAM)) invalidFile()
            val name = header + CENHDR
            header = name + length + data.word(header + CENEXT) + data.word(header + CENCOM)
            if (header > end || local + LOCHDR + length > directory) invalidFile()
            for (i in 0 until length) if (data[name + i] != data[local + LOCHDR + i]) invalidFile()
        }
        if (header != end) invalidFile()
        return headers
    }

    private fun nextOffset(local: Int, compressed: Int): Int {
        val start = local + LOCHDR + data.word(local + LOCNAM) + data.word(local + LOCEXT)
        val end = start + compressed
        if (data.word(local + LOCFLG) and DATA_DESCRIPTOR == 0) return end
        return end + if (data.int(end) == EXTSIG) EXTHDR else EXTHDR - 4
    }

    private fun checkEncryption(flags: Int) {
        if (flags and ENCRYPTION_FLAGS != 0) throw TransferFailure(Reason.ACCOUNT_FILE_ENCRYPTED)
    }

    private fun validName(name: String): Boolean {
        if (name == EXPORT_DATA || name == EXPORT_ATTRIBUTES || name == "files/") return true
        if (!name.startsWith("files/") || '\\' in name || '\u0000' in name) return false
        return !name.contains("//") && !name.contains("/../") && !name.contains("/./") &&
            !name.endsWith("/..") && !name.endsWith("/.")
    }
}
