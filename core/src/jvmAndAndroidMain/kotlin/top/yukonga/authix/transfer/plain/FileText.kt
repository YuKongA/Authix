package top.yukonga.authix.transfer.plain

import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason
import java.io.ByteArrayInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

internal actual fun decodeAccountText(data: ByteArray): String = try {
    val text = when {
        data.size >= 4 && data.int(0) == ZipEntry.LOCSIG.toInt() -> OnePasswordArchive(data).read()
        data.size >= 2 && data.word(0) == 0xfeff -> decode(data, Charsets.UTF_16LE, 2)
        data.size >= 2 && data.word(0) == 0xfffe -> decode(data, Charsets.UTF_16BE, 2)
        else -> decodePlainText(data)
    }
    if ('\u0000' in text) invalidFile()
    text
} catch (_: IOException) {
    invalidFile()
} catch (_: IllegalArgumentException) {
    // Invalid ZIP names and extra fields can include input in the exception message.
    invalidFile()
}

private fun ByteArray.hasUtf8Bom() = size >= 3 && word(0) == 0xbbef && this[2] == 0xbf.toByte()

private fun decodePlainText(data: ByteArray): String {
    if (data.hasUtf8Bom()) return decode(data, Charsets.UTF_8, 3)
    // Look for a run of zero-padded ASCII, even if the first CSV header is localized.
    var little = 0
    var big = 0
    for (i in 0 until minOf(data.size - 1, 128) step 2) {
        val a = data[i].toInt()
        val b = data[i + 1].toInt()
        little = if (a in 9..126 && b == 0) little + 1 else 0
        big = if (b in 9..126 && a == 0) big + 1 else 0
        if (little == 3) return decode(data, Charsets.UTF_16LE)
        if (big == 3) return decode(data, Charsets.UTF_16BE)
    }
    return decode(data, Charsets.UTF_8)
}

private fun decode(data: ByteArray, charset: Charset, start: Int = 0): String {
    val chars = charset.newDecoder().decode(ByteBuffer.wrap(data, start, data.size - start))
    try {
        return chars.toString()
    } finally {
        if (chars.hasArray()) chars.array().fill('\u0000')
    }
}

private fun ByteArray.word(offset: Int): Int {
    if (offset !in 0..size - 2) invalidFile()
    return (this[offset].toInt() and 0xff) or ((this[offset + 1].toInt() and 0xff) shl 8)
}

private fun ByteArray.int(offset: Int): Int = word(offset) or (word(offset + 2) shl 16)

private val accountTree = Regex("""^\s*\{\s*"accounts"\s*:\s*\[""")
private const val EXPORT_DATA = "export.data"
private const val EXPORT_ATTRIBUTES = "export.attributes"
private const val ENCRYPTION_FLAGS = 0x2041 // Encryption, strong encryption, masked local headers.
private const val DATA_DESCRIPTOR = 8

/** Single-disk 1PUX. ZipInputStream checks the payloads, but ignores the central directory entirely. */
private class OnePasswordArchive(private val data: ByteArray) {
    fun read(): String {
        checkEncryption(data.word(ZipEntry.LOCFLG))
        val last = data.size - ZipEntry.ENDHDR
        val end = (last downTo maxOf(0, last - 0xffff)).firstOrNull {
            data.int(it) == ZipEntry.ENDSIG.toInt() && it + data.word(it + ZipEntry.ENDCOM) == last
        } ?: invalidFile()
        val directory = data.int(end + ZipEntry.ENDOFF)
        if (directory !in 0..end || data.int(end + ZipEntry.ENDSIZ) != end - directory) invalidFile()
        val headers = index(directory, end)
        val names = mutableSetOf<String>()
        val scratch = ByteArray(8192)
        var payload: ByteArray? = null
        try {
            ZipInputStream(ByteArrayInputStream(data)).use { zip ->
                var local = 0
                while (local < directory) {
                    val header = headers.remove(local) ?: invalidFile()
                    val entry = zip.nextEntry ?: invalidFile()
                    val name = entry.name
                    if (!names.add(name) || !validName(name)) invalidFile()
                    val size = data.int(header + ZipEntry.CENLEN)
                    val target = if (name == EXPORT_DATA) ByteArray(size) else null
                    if (target != null) payload = target
                    readEntry(zip, size, target, scratch)
                    if (entry.crc.toInt() != data.int(header + ZipEntry.CENCRC) ||
                        entry.compressedSize != data.int(header + ZipEntry.CENSIZ).toLong()
                    ) invalidFile()
                    local = nextOffset(local, entry.compressedSize.toInt())
                }
                if (local != directory || headers.isNotEmpty() || EXPORT_ATTRIBUTES !in names) invalidFile()
            }
            val bytes = payload ?: invalidFile()
            val json = decode(bytes, Charsets.UTF_8, if (bytes.hasUtf8Bom()) 3 else 0)
            if (!accountTree.containsMatchIn(json)) invalidFile()
            return json
        } finally {
            payload?.fill(0)
            scratch.fill(0)
        }
    }

    // Index by local offset, not directory order. Bound the sum before allocating any entry.
    private fun index(directory: Int, end: Int): MutableMap<Int, Int> {
        val count = data.word(end + ZipEntry.ENDTOT)
        if (data.int(end + 4) != 0 || data.word(end + ZipEntry.ENDSUB) != count) invalidFile()
        val headers = mutableMapOf<Int, Int>()
        var header = directory
        var remaining = AccountFiles.MAX_BYTES
        repeat(count) {
            if (header > end - ZipEntry.CENHDR || data.int(header) != ZipEntry.CENSIG.toInt()) invalidFile()
            val local = data.int(header + ZipEntry.CENOFF)
            if (local !in 0..directory - ZipEntry.LOCHDR || data.int(local) != ZipEntry.LOCSIG.toInt()) invalidFile()
            if (headers.put(local, header) != null || data.word(header + ZipEntry.CENDSK) != 0) invalidFile()
            val flags = data.word(header + ZipEntry.CENFLG)
            val localFlags = data.word(local + ZipEntry.LOCFLG)
            checkEncryption(flags or localFlags)
            if (flags != localFlags || data.word(header + ZipEntry.CENHOW) != data.word(local + ZipEntry.LOCHOW)) invalidFile()
            val size = data.int(header + ZipEntry.CENLEN)
            if (size !in 0..remaining) throw TransferFailure(Reason.FILE_SIZE_LIMIT)
            remaining -= size
            val length = data.word(header + ZipEntry.CENNAM)
            if (length != data.word(local + ZipEntry.LOCNAM)) invalidFile()
            val name = header + ZipEntry.CENHDR
            header = name + length + data.word(header + ZipEntry.CENEXT) + data.word(header + ZipEntry.CENCOM)
            if (header > end || local + ZipEntry.LOCHDR + length > directory) invalidFile()
            for (i in 0 until length) if (data[name + i] != data[local + ZipEntry.LOCHDR + i]) invalidFile()
        }
        if (header != end) invalidFile()
        return headers
    }

    private fun nextOffset(local: Int, compressed: Int): Int {
        val start = local + ZipEntry.LOCHDR + data.word(local + ZipEntry.LOCNAM) + data.word(local + ZipEntry.LOCEXT)
        val end = start + compressed
        if (data.word(local + ZipEntry.LOCFLG) and DATA_DESCRIPTOR == 0) return end
        // A streamed entry may omit the four-byte descriptor signature.
        return end + if (data.int(end) == ZipEntry.EXTSIG.toInt()) ZipEntry.EXTHDR else ZipEntry.EXTHDR - 4
    }

    private fun readEntry(zip: ZipInputStream, size: Int, target: ByteArray?, scratch: ByteArray) {
        var read = 0
        while (true) {
            val count = if (target != null && read < size) {
                zip.read(target, read, size - read)
            } else {
                zip.read(scratch, 0, minOf(scratch.size, size - read + 1))
            }
            if (count < 0) break
            read += count
            if (read > size) invalidFile()
        }
        if (read != size) invalidFile()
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
