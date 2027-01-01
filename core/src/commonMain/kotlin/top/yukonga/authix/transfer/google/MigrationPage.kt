package top.yukonga.authix.transfer.google

import top.yukonga.authix.accounts.Account
import top.yukonga.authix.accounts.AccountCodec
import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.otp.Otp
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason
import kotlin.io.encoding.Base64

private const val PREFIX = "otpauth-migration://offline?data="
private const val MAX_URI = 4096
private const val MAX_PER_PAGE = 32
private const val MAX_PAGES = AccountCodec.MAX_COUNT / MAX_PER_PAGE

private fun invalid(): Nothing = throw TransferFailure(Reason.MIGRATION_INVALID)

internal fun decodeMigrationPage(uri: String): MigrationPage {
    if (uri.length > MAX_URI) throw TransferFailure(Reason.MIGRATION_SIZE_LIMIT)
    if (!uri.startsWith(PREFIX)) invalid()
    val encoded = ByteArray(uri.length - PREFIX.length)
    try {
        // Decode URI escapes, not form data: a literal '+' is a Base64 symbol.
        var src = PREFIX.length
        var length = 0
        while (src < uri.length) {
            val c = uri[src++]
            if (c.code > 127) invalid()
            encoded[length++] = if (c == '%') {
                if (src + 2 > uri.length) invalid()
                (hex(uri[src++]) * 16 + hex(uri[src++])).toByte()
            } else {
                c.code.toByte()
            }
        }
        if (length == 0 || length % 4 != 0) invalid()
        val bytes = ByteArray(length / 4 * 3)
        var parsed = false
        try {
            val size = Base64.decodeIntoByteArray(encoded, bytes, endIndex = length)
            val page = MigrationPage(bytes, size)
            parsed = true
            return page
        } catch (_: IllegalArgumentException) {
            invalid()
        } catch (_: CharacterCodingException) {
            invalid()
        } finally {
            if (!parsed) bytes.fill(0)
        }
    } finally {
        encoded.fill(0)
    }
}

private fun hex(c: Char): Int = if (c.code <= 127) c.digitToIntOrNull(16) ?: invalid() else invalid()

/** Keep one wipeable wire image for duplicate comparison. Secrets are slices until all pages arrive. */
internal class MigrationPage(private val bytes: ByteArray, private val size: Int) {
    val id: Int
    val total: Int
    val index: Int
    private val entries = mutableListOf<Entry>()

    init {
        val input = Reader(bytes, 0, size)
        var version = 0
        var count = 0
        var page = 0
        var batch: Int? = null
        while (input.hasNext()) {
            when (input.tag(repeatFirst = true)) {
                0x0a -> {
                    if (entries.size == MAX_PER_PAGE) throw TransferFailure(Reason.MIGRATION_ACCOUNT_LIMIT)
                    entries.add(input.field().entry())
                }

                0x10 -> version = input.int32()

                0x18 -> count = input.int32()

                0x20 -> page = input.int32()

                0x28 -> batch = input.int32()

                else -> invalid()
            }
        }
        if (version != 1) throw TransferFailure(Reason.MIGRATION_VERSION)
        if (count > MAX_PAGES) throw TransferFailure(Reason.MIGRATION_PAGE_LIMIT)
        if (entries.isEmpty() || page !in 0 until count || (count > 1 && batch == null)) invalid()
        id = batch ?: 0
        total = count
        index = page
    }

    fun samePayload(other: MigrationPage) = size == other.size && bytes.contentEquals(other.bytes)

    fun clear() = bytes.fill(0)

    fun appendTo(accounts: MutableList<Account>, rejected: MutableList<MigrationRejection>) {
        entries.forEachIndexed { row, entry ->
            val reason = entry.appendTo(bytes, accounts)
            if (reason != null) rejected.add(MigrationRejection(index + 1, row + 1, reason))
        }
    }
}

private class Entry {
    var secretStart = 0
    var secretEnd = 0
    var name = ""
    var issuer = ""
    var algorithm = 0
    var digits = 0
    var type = 0
    var counter = 0L

    fun appendTo(bytes: ByteArray, accounts: MutableList<Account>): MigrationRejection.Reason? {
        if (type == 1) return MigrationRejection.Reason.HOTP
        if (type != 2 || counter != 0L) return MigrationRejection.Reason.NOT_TOTP
        val hash = when (algorithm) {
            1 -> Algorithm.SHA1
            2 -> Algorithm.SHA256
            3 -> Algorithm.SHA512
            else -> return MigrationRejection.Reason.ALGORITHM
        }
        val width = when (digits) {
            1 -> 6
            2 -> 8
            else -> return MigrationRejection.Reason.DIGITS
        }
        val label = if (issuer.isNotEmpty() && name.startsWith("$issuer:")) {
            name.substring(issuer.length + 1).trimStart(' ')
        } else {
            name
        }
        val secret = bytes.copyOfRange(secretStart, secretEnd)
        var added = false
        try {
            val otp = try {
                Otp(issuer, label, secret, hash, width)
            } catch (_: IllegalArgumentException) {
                return MigrationRejection.Reason.INVALID_ACCOUNT
            }
            accounts.add(Account(otp))
            added = true
            return null
        } finally {
            if (!added) secret.fill(0)
        }
    }
}

/** Only the v1 schema's single-byte tags, canonical varints and bounded length-delimited fields. */
private class Reader(private val bytes: ByteArray, private var pos: Int, private val end: Int) {
    private var seen = 0

    fun hasNext() = pos < end

    private fun byte(): Int {
        if (!hasNext()) invalid()
        return bytes[pos++].toInt() and 255
    }

    fun tag(repeatFirst: Boolean = false): Int {
        val tag = byte()
        if (repeatFirst && tag == 0x0a) return tag
        val bit = 1 shl (tag ushr 3)
        if (seen and bit != 0) invalid()
        seen = seen or bit
        return tag
    }

    private fun varint(): Long {
        var value = 0L
        for (shift in 0..63 step 7) {
            val b = byte()
            if ((shift == 63 && b != 1) || (shift > 0 && b == 0)) invalid()
            value = value or ((b and 127).toLong() shl shift)
            if (b < 128) return value
        }
        invalid()
    }

    fun int32(): Int {
        // Negative protobuf int32 values (notably batch IDs) are sign-extended to ten bytes.
        val value = varint()
        if (value !in Int.MIN_VALUE..Int.MAX_VALUE) invalid()
        return value.toInt()
    }

    fun field(): Reader {
        val length = int32()
        if (length !in 0..end - pos) invalid()
        val start = pos
        pos += length
        return Reader(bytes, start, pos)
    }

    private fun text() = bytes.decodeToString(pos, end, throwOnInvalidSequence = true)

    fun entry(): Entry {
        if (!hasNext()) invalid()
        val entry = Entry()
        while (hasNext()) {
            when (tag()) {
                0x0a -> {
                    val secret = field()
                    entry.secretStart = secret.pos
                    entry.secretEnd = secret.end
                }

                0x12 -> entry.name = field().text()

                0x1a -> entry.issuer = field().text()

                0x20 -> entry.algorithm = int32()

                0x28 -> entry.digits = int32()

                0x30 -> entry.type = int32()

                0x38 -> entry.counter = varint()

                else -> invalid()
            }
        }
        return entry
    }
}
