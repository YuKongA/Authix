package top.yukonga.authix.qr

import top.yukonga.authix.transfer.QrMatrix
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason
import kotlin.math.abs

/**
 * Pure Kotlin ISO/IEC 18004 QR Code encoder (Byte mode, Versions 1..40, EC Level M with L fallback).
 * Output includes the standard 4-module quiet zone border.
 */
object QrEncoder {
    private const val QUIET_ZONE = 4

    // ISO/IEC 18004 Table 9: EC codewords per block and number of blocks for Versions 1..40.
    private val eccPerBlockM = intArrayOf(
        0,
        10, 16, 26, 18, 24, 16, 18, 22, 22, 26,
        30, 22, 22, 24, 24, 28, 28, 26, 26, 26,
        26, 28, 28, 28, 28, 28, 28, 28, 28, 28,
        28, 28, 28, 28, 28, 28, 28, 28, 28, 28,
    )
    private val numBlocksM = intArrayOf(
        0,
        1, 1, 1, 2, 2, 4, 4, 4, 5, 5,
        5, 8, 9, 9, 10, 10, 11, 13, 14, 16,
        17, 17, 18, 20, 21, 23, 25, 26, 28, 29,
        31, 33, 35, 37, 38, 40, 43, 45, 47, 49,
    )
    private val eccPerBlockL = intArrayOf(
        0,
        7, 10, 15, 20, 26, 18, 20, 24, 30, 18,
        20, 24, 26, 30, 22, 24, 28, 30, 28, 28,
        28, 28, 30, 30, 26, 28, 30, 30, 30, 30,
        30, 30, 30, 30, 30, 30, 30, 30, 30, 30,
    )
    private val numBlocksL = intArrayOf(
        0,
        1, 1, 1, 1, 1, 2, 2, 2, 2, 4,
        4, 4, 4, 4, 6, 6, 6, 6, 7, 8,
        8, 9, 9, 10, 12, 12, 12, 13, 14, 15,
        16, 17, 18, 19, 19, 20, 21, 22, 24, 25,
    )

    private enum class EcLevel(val formatBits: Int, val eccPerBlock: IntArray, val numBlocks: IntArray) {
        M(0, eccPerBlockM, numBlocksM),
        L(1, eccPerBlockL, numBlocksL),
    }

    fun encode(value: String): QrMatrix {
        val payload = try {
            value.encodeToByteArray(throwOnInvalidSequence = true)
        } catch (_: CharacterCodingException) {
            throw TransferFailure(Reason.QR_EXPORT)
        }
        try {
            val (version, level) = selectVersion(payload.size)
            val dataCodewords = encodeDataCodewords(payload, version, level)
            val allCodewords = try {
                addEccAndInterleave(dataCodewords, version, level)
            } finally {
                dataCodewords.fill(0)
            }
            return try {
                buildMatrix(version, level, allCodewords)
            } finally {
                allCodewords.fill(0)
            }
        } finally {
            payload.fill(0)
        }
    }

    private fun selectVersion(byteCount: Int): Pair<Int, EcLevel> {
        for (level in listOf(EcLevel.M, EcLevel.L)) {
            for (ver in 1..40) {
                val capacityBits = dataCodewordsCount(ver, level) * 8
                val headerBits = 4 + if (ver <= 9) 8 else 16
                if (headerBits + byteCount * 8 <= capacityBits) return ver to level
            }
        }
        throw TransferFailure(Reason.QR_CAPACITY)
    }

    private fun rawDataModules(version: Int): Int {
        var result = (16 * version + 128) * version + 64
        if (version >= 2) {
            val alignCount = version / 7 + 2
            result -= (25 * alignCount - 10) * alignCount - 55
            if (version >= 7) result -= 36
        }
        return result
    }

    private fun dataCodewordsCount(version: Int, level: EcLevel): Int = rawDataModules(version) / 8 - level.eccPerBlock[version] * level.numBlocks[version]

    private fun encodeDataCodewords(payload: ByteArray, version: Int, level: EcLevel): ByteArray {
        val capacityBytes = dataCodewordsCount(version, level)
        val out = ByteArray(capacityBytes)
        var bitPos = 0

        fun appendBits(value: Int, length: Int) {
            for (i in length - 1 downTo 0) {
                if ((value ushr i) and 1 != 0) {
                    out[bitPos ushr 3] = (out[bitPos ushr 3].toInt() or (1 shl (7 - (bitPos and 7)))).toByte()
                }
                bitPos++
            }
        }

        // Byte mode indicator (0100) + character count indicator + payload bytes.
        appendBits(0b0100, 4)
        appendBits(payload.size, if (version <= 9) 8 else 16)
        for (b in payload) appendBits(b.toInt() and 0xff, 8)

        // Terminator (up to 4 zero bits) and byte alignment.
        val capacityBits = capacityBytes * 8
        bitPos += minOf(4, capacityBits - bitPos)
        bitPos = (bitPos + 7) and 7.inv()

        var byteIndex = bitPos ushr 3
        var pad = 0xec
        while (byteIndex < capacityBytes) {
            out[byteIndex++] = pad.toByte()
            pad = pad xor (0xec xor 0x11)
        }
        return out
    }

    private fun addEccAndInterleave(data: ByteArray, version: Int, level: EcLevel): ByteArray {
        val totalCodewords = rawDataModules(version) / 8
        val numBlocks = level.numBlocks[version]
        val eccLen = level.eccPerBlock[version]
        val numShortBlocks = numBlocks - totalCodewords % numBlocks
        val shortBlockLen = totalCodewords / numBlocks
        val divisor = rsDivisor(eccLen)

        val blocks = Array(numBlocks) { ByteArray(0) }
        var offset = 0
        try {
            for (i in 0 until numBlocks) {
                val dataLen = shortBlockLen - eccLen + if (i < numShortBlocks) 0 else 1
                val block = ByteArray(dataLen + eccLen)
                data.copyInto(block, 0, offset, offset + dataLen)
                offset += dataLen
                rsComputeRemainder(block, dataLen, divisor, eccLen)
                blocks[i] = block
            }

            val result = ByteArray(totalCodewords)
            var outIdx = 0
            val maxDataLen = shortBlockLen - eccLen + if (numShortBlocks < numBlocks) 1 else 0
            for (col in 0 until maxDataLen) {
                for (b in 0 until numBlocks) {
                    if (col < blocks[b].size - eccLen) result[outIdx++] = blocks[b][col]
                }
            }
            for (col in 0 until eccLen) {
                for (b in 0 until numBlocks) {
                    result[outIdx++] = blocks[b][blocks[b].size - eccLen + col]
                }
            }
            return result
        } finally {
            blocks.forEach { it.fill(0) }
        }
    }

    private fun rsDivisor(degree: Int): ByteArray {
        val result = ByteArray(degree)
        result[degree - 1] = 1
        var root = 1
        for (i in 0 until degree) {
            for (j in 0 until degree) {
                result[j] = gfMultiply(result[j].toInt() and 0xff, root).toByte()
                if (j + 1 < degree) {
                    result[j] = (result[j].toInt() xor (result[j + 1].toInt() and 0xff)).toByte()
                }
            }
            root = gfMultiply(root, 0x02)
        }
        return result
    }

    private fun rsComputeRemainder(block: ByteArray, dataLen: Int, divisor: ByteArray, eccLen: Int) {
        val rem = ByteArray(eccLen)
        try {
            for (i in 0 until dataLen) {
                val factor = (block[i].toInt() xor rem[0].toInt()) and 0xff
                rem.copyInto(rem, 0, 1, eccLen)
                rem[eccLen - 1] = 0
                for (j in 0 until eccLen) {
                    rem[j] = (rem[j].toInt() xor gfMultiply(divisor[j].toInt() and 0xff, factor)).toByte()
                }
            }
            rem.copyInto(block, dataLen)
        } finally {
            rem.fill(0)
        }
    }

    private fun gfMultiply(x: Int, y: Int): Int {
        var z = 0
        for (i in 7 downTo 0) {
            z = (z shl 1) xor ((z ushr 7) * 0x11d)
            z = z xor (((y ushr i) and 1) * x)
        }
        return z
    }

    private fun buildMatrix(version: Int, level: EcLevel, codewords: ByteArray): QrMatrix {
        val size = version * 4 + 17
        val modules = BooleanArray(size * size)
        val isFunction = BooleanArray(size * size)

        fun setFunction(x: Int, y: Int, dark: Boolean) {
            val idx = y * size + x
            modules[idx] = dark
            isFunction[idx] = true
        }

        // Timing patterns
        for (i in 0 until size) {
            setFunction(6, i, i % 2 == 0)
            setFunction(i, 6, i % 2 == 0)
        }

        // Three finder patterns + separators
        fun drawFinder(cx: Int, cy: Int) {
            for (dy in -4..4) {
                for (dx in -4..4) {
                    val x = cx + dx
                    val y = cy + dy
                    if (x in 0 until size && y in 0 until size) {
                        val dist = maxOf(abs(dx), abs(dy))
                        setFunction(x, y, dist != 2 && dist != 4)
                    }
                }
            }
        }
        drawFinder(3, 3)
        drawFinder(size - 4, 3)
        drawFinder(3, size - 4)

        // Alignment patterns (Versions 2..40)
        if (version >= 2) {
            val positions = alignmentPositions(version, size)
            for (i in positions.indices) {
                for (j in positions.indices) {
                    if ((i == 0 && j == 0) || (i == 0 && j == positions.lastIndex) || (i == positions.lastIndex && j == 0)) {
                        continue
                    }
                    val cx = positions[i]
                    val cy = positions[j]
                    for (dy in -2..2) {
                        for (dx in -2..2) {
                            setFunction(cx + dx, cy + dy, maxOf(abs(dx), abs(dy)) != 1)
                        }
                    }
                }
            }
        }

        // Reserve format info cells (populated per mask below) and dark module
        drawFormatBits(size, level, 0, ::setFunction)

        // Version info (Versions 7..40)
        if (version >= 7) {
            var rem = version
            repeat(12) { rem = (rem shl 1) xor ((rem ushr 11) * 0x1f25) }
            val bits = (version shl 12) or rem
            for (i in 0 until 18) {
                val dark = ((bits ushr i) and 1) != 0
                val a = size - 11 + i % 3
                val b = i / 3
                setFunction(a, b, dark)
                setFunction(b, a, dark)
            }
        }

        // Place data + ECC codewords in zigzag order
        var bitIndex = 0
        val totalBits = codewords.size * 8
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right = 5
            for (vert in 0 until size) {
                val upward = ((right + 1) and 2) == 0
                val y = if (upward) size - 1 - vert else vert
                for (j in 0..1) {
                    val x = right - j
                    val idx = y * size + x
                    if (!isFunction[idx]) {
                        val dark = if (bitIndex < totalBits) {
                            ((codewords[bitIndex ushr 3].toInt() ushr (7 - (bitIndex and 7))) and 1) != 0
                        } else {
                            false
                        }
                        modules[idx] = dark
                        bitIndex++
                    }
                }
            }
            right -= 2
        }

        // Select optimal mask (0..7) using ISO/IEC 18004 penalty score
        var bestMask = 0
        var minPenalty = Int.MAX_VALUE
        for (mask in 0..7) {
            applyMask(size, modules, isFunction, mask)
            drawFormatBits(size, level, mask, ::setFunction)
            val penalty = penaltyScore(size, modules)
            if (penalty < minPenalty) {
                minPenalty = penalty
                bestMask = mask
            }
            applyMask(size, modules, isFunction, mask) // undo
        }
        applyMask(size, modules, isFunction, bestMask)
        drawFormatBits(size, level, bestMask, ::setFunction)

        // Emit QrMatrix with 4-module quiet zone
        val fullSide = size + QUIET_ZONE * 2
        val pixels = BooleanArray(fullSide * fullSide)
        for (y in 0 until size) {
            for (x in 0 until size) {
                if (modules[y * size + x]) {
                    pixels[(y + QUIET_ZONE) * fullSide + (x + QUIET_ZONE)] = true
                }
            }
        }
        modules.fill(false)
        return QrMatrix(fullSide, pixels)
    }

    private fun alignmentPositions(version: Int, size: Int): IntArray {
        val count = version / 7 + 2
        val step = if (version == 32) 26 else ((version * 4 + count * 2 + 1) / (count * 2 - 2)) * 2
        val result = IntArray(count)
        result[0] = 6
        var pos = size - 7
        for (i in count - 1 downTo 1) {
            result[i] = pos
            pos -= step
        }
        return result
    }

    private fun drawFormatBits(
        size: Int,
        level: EcLevel,
        mask: Int,
        setFunction: (Int, Int, Boolean) -> Unit,
    ) {
        val data = (level.formatBits shl 3) or mask
        var rem = data
        repeat(10) { rem = (rem shl 1) xor ((rem ushr 9) * 0x537) }
        val bits = ((data shl 10) or rem) xor 0x5412

        for (i in 0..5) setFunction(8, i, ((bits ushr i) and 1) != 0)
        setFunction(8, 7, ((bits ushr 6) and 1) != 0)
        setFunction(8, 8, ((bits ushr 7) and 1) != 0)
        setFunction(7, 8, ((bits ushr 8) and 1) != 0)
        for (i in 9..14) setFunction(14 - i, 8, ((bits ushr i) and 1) != 0)

        for (i in 0..7) setFunction(size - 1 - i, 8, ((bits ushr i) and 1) != 0)
        for (i in 8..14) setFunction(8, size - 15 + i, ((bits ushr i) and 1) != 0)
        setFunction(8, size - 8, true) // Dark module
    }

    private fun applyMask(size: Int, modules: BooleanArray, isFunction: BooleanArray, mask: Int) {
        for (y in 0 until size) {
            for (x in 0 until size) {
                val idx = y * size + x
                if (isFunction[idx]) continue
                val invert = when (mask) {
                    0 -> (x + y) % 2 == 0
                    1 -> y % 2 == 0
                    2 -> x % 3 == 0
                    3 -> (x + y) % 3 == 0
                    4 -> (x / 3 + y / 2) % 2 == 0
                    5 -> (x * y) % 2 + (x * y) % 3 == 0
                    6 -> ((x * y) % 2 + (x * y) % 3) % 2 == 0
                    7 -> ((x + y) % 2 + (x * y) % 3) % 2 == 0
                    else -> false
                }
                if (invert) modules[idx] = !modules[idx]
            }
        }
    }

    private fun penaltyScore(size: Int, modules: BooleanArray): Int {
        var score = 0

        // Rule 1 & Rule 3 along rows and columns
        val history = IntArray(7)
        fun finderPenaltyAddHistory(runLength: Int) {
            for (i in 6 downTo 1) history[i] = history[i - 1]
            history[0] = runLength
        }
        fun finderPenaltyCountPatterns(): Int {
            val n = history[1]
            if (n <= 0) return 0
            val core = history[2] == n && history[3] == 3 * n && history[4] == n && history[5] == n
            var hits = 0
            if (core && history[0] >= 4 * n && history[6] >= n) hits++
            if (core && history[6] >= 4 * n && history[0] >= n) hits++
            return hits
        }

        // Rows
        for (y in 0 until size) {
            history.fill(0)
            var runColor = false
            var runLen = 0
            for (x in 0 until size) {
                val color = modules[y * size + x]
                if (color == runColor) {
                    runLen++
                    if (runLen == 5) {
                        score += 3
                    } else if (runLen > 5) {
                        score++
                    }
                } else {
                    finderPenaltyAddHistory(runLen)
                    if (!runColor) score += finderPenaltyCountPatterns() * 40
                    runColor = color
                    runLen = 1
                }
            }
            if (runColor) finderPenaltyAddHistory(runLen)
            finderPenaltyAddHistory(if (runColor) 0 else runLen)
            score += finderPenaltyCountPatterns() * 40
        }

        // Columns
        for (x in 0 until size) {
            history.fill(0)
            var runColor = false
            var runLen = 0
            for (y in 0 until size) {
                val color = modules[y * size + x]
                if (color == runColor) {
                    runLen++
                    if (runLen == 5) {
                        score += 3
                    } else if (runLen > 5) {
                        score++
                    }
                } else {
                    finderPenaltyAddHistory(runLen)
                    if (!runColor) score += finderPenaltyCountPatterns() * 40
                    runColor = color
                    runLen = 1
                }
            }
            if (runColor) finderPenaltyAddHistory(runLen)
            finderPenaltyAddHistory(if (runColor) 0 else runLen)
            score += finderPenaltyCountPatterns() * 40
        }

        // Rule 2: 2x2 blocks of same color
        for (y in 0 until size - 1) {
            for (x in 0 until size - 1) {
                val c = modules[y * size + x]
                if (c == modules[y * size + x + 1] &&
                    c == modules[(y + 1) * size + x] &&
                    c == modules[(y + 1) * size + x + 1]
                ) {
                    score += 3
                }
            }
        }

        // Rule 4: balance of dark vs light modules
        var dark = 0
        for (m in modules) if (m) dark++
        val total = size * size
        val k = (abs(dark * 20 - total * 10) + total - 1) / total - 1
        score += maxOf(0, k) * 10

        return score
    }
}
