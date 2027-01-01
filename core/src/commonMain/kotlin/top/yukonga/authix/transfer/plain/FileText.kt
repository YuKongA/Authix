package top.yukonga.authix.transfer.plain

import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason

internal fun decodeAccountText(data: ByteArray): String = try {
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
    // Look for a run of zero-padded ASCII, even if the first CSV header is localized.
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

private fun decodeUtf8(data: ByteArray, start: Int): String = data.decodeToString(startIndex = start, endIndex = data.size, throwOnInvalidSequence = true)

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
        // Reject unpaired surrogates strictly rather than substituting U+FFFD.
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
private const val ENCRYPTION_FLAGS = 0x2041 // Encryption, strong encryption, masked local headers.
private const val DATA_DESCRIPTOR = 8
private const val EXPORT_DATA = "export.data"
private const val EXPORT_ATTRIBUTES = "export.attributes"
private val accountTree = Regex("""^\s*\{\s*"accounts"\s*:\s*\[""")

/** Single-disk 1PUX reader with full central directory, CRC32, and RFC 1951 verification. */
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
                // Validate data descriptor fields when streaming flag is set.
                val flags = data.word(local + LOCFLG)
                val descriptorStart = dataStart + compressedSize
                if (flags and DATA_DESCRIPTOR != 0) {
                    val hasSig = descriptorStart <= directory - 4 && data.int(descriptorStart) == EXTSIG
                    val descBase = descriptorStart + if (hasSig) 4 else 0
                    if (descBase + 12 > directory) invalidFile()
                    if (data.int(descBase) != expectedCrc ||
                        data.int(descBase + 4) != compressedSize ||
                        data.int(descBase + 8) != uncompressedSize
                    ) {
                        invalidFile()
                    }
                }
                val expanded = extract(dataStart, compressedSize, uncompressedSize, method)
                try {
                    if (Crc32.compute(expanded) != expectedCrc) invalidFile()
                    if (name == EXPORT_DATA) payload = expanded.copyOf()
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

        METHOD_DEFLATED -> RawDeflate.inflate(data, start, compressedSize, uncompressedSize)

        else -> invalidFile()
    }

    // Index by local offset, not directory order. Bound the sum before allocating any entry.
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
        return end + if (end <= data.size - 4 && data.int(end) == EXTSIG) EXTHDR else EXTHDR - 4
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

private object Crc32 {
    private val table = IntArray(256) { i ->
        var c = i
        repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0xedb88320.toInt() else c ushr 1 }
        c
    }

    fun compute(bytes: ByteArray): Int {
        var crc = -1
        for (byte in bytes) {
            crc = table[(crc xor (byte.toInt() and 0xff)) and 0xff] xor (crc ushr 8)
        }
        return crc.inv()
    }
}

/** Pure Kotlin RFC 1951 raw DEFLATE decompressor with strict length and stream-end checks. */
private object RawDeflate {
    private val lengthBase = intArrayOf(
        3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31,
        35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258,
    )
    private val lengthExtra = intArrayOf(
        0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2,
        3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0,
    )
    private val distBase = intArrayOf(
        1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193,
        257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577,
    )
    private val distExtra = intArrayOf(
        0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6,
        7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13,
    )
    private val codeLengthOrder = intArrayOf(16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15)

    private val fixedLitLen = HuffmanTree.build(
        IntArray(288) { i ->
            when {
                i <= 143 -> 8
                i <= 255 -> 9
                i <= 279 -> 7
                else -> 8
            }
        },
    )
    private val fixedDist = HuffmanTree.build(IntArray(32) { 5 })

    fun inflate(input: ByteArray, start: Int, compressedSize: Int, expectedSize: Int): ByteArray {
        val out = ByteArray(expectedSize)
        var outPos = 0
        var done = false
        try {
            val bits = BitReader(input, start, start + compressedSize)
            var finalBlock = false
            while (!finalBlock) {
                finalBlock = bits.readBits(1) == 1
                when (bits.readBits(2)) {
                    0 -> {
                        bits.alignByte()
                        val len = bits.readByte() or (bits.readByte() shl 8)
                        val nlen = bits.readByte() or (bits.readByte() shl 8)
                        if ((len xor 0xffff) != nlen) invalidFile()
                        if (outPos + len > expectedSize) invalidFile()
                        bits.copyBytes(out, outPos, len)
                        outPos += len
                    }

                    1 -> outPos = decodeBlock(bits, fixedLitLen, fixedDist, out, outPos, expectedSize)

                    2 -> {
                        val hlit = bits.readBits(5) + 257
                        val hdist = bits.readBits(5) + 1
                        val hclen = bits.readBits(4) + 4
                        if (hlit > 286 || hdist > 30) invalidFile()
                        val codeLengths = IntArray(19)
                        for (i in 0 until hclen) codeLengths[codeLengthOrder[i]] = bits.readBits(3)
                        val codeTree = HuffmanTree.build(codeLengths)
                        val lengths = IntArray(hlit + hdist)
                        var idx = 0
                        while (idx < lengths.size) {
                            when (val sym = codeTree.decode(bits)) {
                                in 0..15 -> lengths[idx++] = sym

                                16 -> {
                                    if (idx == 0) invalidFile()
                                    val repeat = bits.readBits(2) + 3
                                    if (idx + repeat > lengths.size) invalidFile()
                                    val prev = lengths[idx - 1]
                                    repeat(repeat) { lengths[idx++] = prev }
                                }

                                17 -> {
                                    val repeat = bits.readBits(3) + 3
                                    if (idx + repeat > lengths.size) invalidFile()
                                    idx += repeat
                                }

                                18 -> {
                                    val repeat = bits.readBits(7) + 11
                                    if (idx + repeat > lengths.size) invalidFile()
                                    idx += repeat
                                }

                                else -> invalidFile()
                            }
                        }
                        if (lengths[256] == 0) invalidFile()
                        val litTree = HuffmanTree.build(lengths.copyOfRange(0, hlit))
                        val distTree = HuffmanTree.build(lengths.copyOfRange(hlit, hlit + hdist))
                        outPos = decodeBlock(bits, litTree, distTree, out, outPos, expectedSize)
                    }

                    else -> invalidFile()
                }
            }
            bits.alignByte()
            if (outPos != expectedSize || !bits.atEnd()) invalidFile()
            done = true
            return out
        } finally {
            if (!done) out.fill(0)
        }
    }

    private fun decodeBlock(
        bits: BitReader,
        litTree: HuffmanTree,
        distTree: HuffmanTree,
        out: ByteArray,
        startPos: Int,
        expectedSize: Int,
    ): Int {
        var pos = startPos
        while (true) {
            val sym = litTree.decode(bits)
            when {
                sym < 256 -> {
                    if (pos >= expectedSize) invalidFile()
                    out[pos++] = sym.toByte()
                }

                sym == 256 -> return pos

                sym in 257..285 -> {
                    val lenIdx = sym - 257
                    val length = lengthBase[lenIdx] + bits.readBits(lengthExtra[lenIdx])
                    val distSym = distTree.decode(bits)
                    if (distSym !in 0..29) invalidFile()
                    val distance = distBase[distSym] + bits.readBits(distExtra[distSym])
                    if (distance > pos || pos + length > expectedSize) invalidFile()
                    repeat(length) {
                        out[pos] = out[pos - distance]
                        pos++
                    }
                }

                else -> invalidFile()
            }
        }
    }

    private class BitReader(private val data: ByteArray, private var pos: Int, private val end: Int) {
        private var buffer = 0
        private var count = 0

        fun readBits(n: Int): Int {
            if (n == 0) return 0
            while (count < n) {
                if (pos >= end) invalidFile()
                buffer = buffer or ((data[pos++].toInt() and 0xff) shl count)
                count += 8
            }
            val result = buffer and ((1 shl n) - 1)
            buffer = buffer ushr n
            count -= n
            return result
        }

        fun alignByte() {
            val discard = count and 7
            if (discard > 0) {
                buffer = buffer ushr discard
                count -= discard
            }
        }

        fun readByte(): Int {
            if (count >= 8) {
                val b = buffer and 0xff
                buffer = buffer ushr 8
                count -= 8
                return b
            }
            if (pos >= end) invalidFile()
            return data[pos++].toInt() and 0xff
        }

        fun copyBytes(dest: ByteArray, destOffset: Int, length: Int) {
            var remaining = length
            var dst = destOffset
            while (remaining > 0 && count >= 8) {
                dest[dst++] = readByte().toByte()
                remaining--
            }
            if (pos + remaining > end) invalidFile()
            data.copyInto(dest, dst, pos, pos + remaining)
            pos += remaining
        }

        fun atEnd(): Boolean = pos == end && count == 0
    }

    private class HuffmanTree private constructor(
        private val counts: IntArray,
        private val symbols: IntArray,
    ) {
        fun decode(bits: BitReader): Int {
            var code = 0
            var first = 0
            var index = 0
            for (len in 1..MAX_BITS) {
                code = (code shl 1) or bits.readBits(1)
                val count = counts[len]
                if (code - count < first) return symbols[index + (code - first)]
                index += count
                first = (first + count) shl 1
            }
            invalidFile()
        }

        companion object {
            private const val MAX_BITS = 15

            fun build(lengths: IntArray): HuffmanTree {
                val counts = IntArray(MAX_BITS + 1)
                for (len in lengths) {
                    if (len !in 0..MAX_BITS) invalidFile()
                    if (len > 0) counts[len]++
                }
                // Check for oversubscribed Huffman tree.
                var left = 1
                for (len in 1..MAX_BITS) {
                    left = (left shl 1) - counts[len]
                    if (left < 0) invalidFile()
                }
                val offsets = IntArray(MAX_BITS + 1)
                var total = 0
                for (len in 1..MAX_BITS) {
                    offsets[len] = total
                    total += counts[len]
                }
                val symbols = IntArray(total)
                for (sym in lengths.indices) {
                    val len = lengths[sym]
                    if (len > 0) symbols[offsets[len]++] = sym
                }
                return HuffmanTree(counts, symbols)
            }
        }
    }
}
