package top.yukonga.authix.transfer.plain

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.accounts.AccountCodec
import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.otp.Base32
import top.yukonga.authix.otp.InputFailure
import top.yukonga.authix.otp.Otp
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason

enum class AccountFormat { JSON, CSV }

/** Only positions and categories may leave the reader, never rejected values or password fields. */
data class FileIssue(val index: Int, val reason: Reason) {
    enum class Reason { INVALID, MISSING_NAME, MISSING_KEY, KEY, TYPE, ALGORITHM, DIGITS, PERIOD, CONFLICT, URI, COLUMNS }
}

internal class DecodedAccounts(
    val format: AccountFormat,
    val accounts: List<Account>,
    val issues: List<FileIssue>,
    val skipped: Int,
)

internal fun invalidFile(): Nothing = throw TransferFailure(Reason.ACCOUNT_FILE_INVALID)

internal fun fieldKey(raw: String): String = when (val key = raw.trim().lowercase()) {
    "issuer", "name", "secret", "algorithm", "digits", "period", "group", "type", "counter" -> key
    "account", "username", "label" -> "name"
    "service" -> "issuer"
    "key" -> "secret"
    "algo" -> "algorithm"
    "interval" -> "period"
    else -> ""
}

/** Portable TOTP records. Never export local vault IDs, unlock settings or device keys. */
object AccountFiles {
    // Allow room for Base32 expansion, escaping and field names over the 8 MiB vault payload.
    const val MAX_BYTES = 16 * 1024 * 1024

    internal fun detect(data: ByteArray): AccountFormat {
        val bom = data.size >= 3 && data[0] == 0xef.toByte() && data[1] == 0xbb.toByte() && data[2] == 0xbf.toByte()
        var i = if (bom) 3 else 0
        while (i < data.size && data[i].toInt().toChar().isWhitespace()) i++
        return when (data.getOrNull(i)?.toInt()?.toChar()) {
            '[', '{' -> AccountFormat.JSON
            else -> AccountFormat.CSV
        }
    }

    /** The caller owns the input buffer. Only a completely validated list changes hands. */
    internal suspend fun decode(format: AccountFormat, data: ByteArray): List<Account> {
        if (data.size > MAX_BYTES) throw TransferFailure(Reason.FILE_SIZE_LIMIT)
        val accounts = mutableListOf<Account>()
        var delivered = false
        try {
            withContext(Dispatchers.Default) {
                val text = data.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
                fun append(fields: Map<String, String>) {
                    ensureActive()
                    if (accounts.size == AccountCodec.MAX_COUNT) throw TransferFailure(Reason.ACCOUNT_FILE_COUNT)
                    accounts.add(parse(fields))
                }
                when (format) {
                    AccountFormat.JSON -> JsonAccounts.read(text, ::append)
                    AccountFormat.CSV -> CsvAccounts.read(text, ::append)
                }
                if (accounts.isEmpty()) throw TransferFailure(Reason.ACCOUNT_FILE_EMPTY)
            }
            delivered = true
            return accounts
        } catch (_: CharacterCodingException) {
            invalidFile()
        } catch (_: InputFailure) {
            invalidFile()
        } finally {
            if (!delivered) accounts.forEach(Account::clear)
        }
    }

    private fun parse(fields: Map<String, String>): Account {
        fun value(key: String, default: String) = fields[key]?.trim()?.ifEmpty { default } ?: default
        if (!value("type", "totp").equals("totp", ignoreCase = true) || !fields["counter"].isNullOrBlank()) {
            throw TransferFailure(Reason.ACCOUNT_FILE_TYPE)
        }
        val algorithm = when (value("algorithm", "SHA1").uppercase()) {
            "SHA1", "SHA-1" -> Algorithm.SHA1
            "SHA256", "SHA-256" -> Algorithm.SHA256
            "SHA512", "SHA-512" -> Algorithm.SHA512
            else -> invalidFile()
        }
        val digits = value("digits", "6").toIntOrNull() ?: invalidFile()
        val period = value("period", "30").toIntOrNull() ?: invalidFile()
        val name = fields["name"] ?: invalidFile()
        val key = fields["secret"] ?: invalidFile()
        val secret = Base32.decode(key.trim().replace(" ", ""))
        try {
            val otp = Otp(fields["issuer"].orEmpty(), name, secret, algorithm, digits, period)
            return Account(otp, fields["group"].orEmpty())
        } catch (failure: InputFailure) {
            secret.fill(0)
            throw failure
        }
    }

    /** The recipient must wipe the returned plaintext after writing it. */
    internal suspend fun encode(format: AccountFormat, accounts: List<Account>): ByteArray {
        if (accounts.isEmpty()) throw TransferFailure(Reason.ACCOUNT_FILE_EMPTY)
        if (accounts.size > AccountCodec.MAX_COUNT) throw TransferFailure(Reason.ACCOUNT_FILE_COUNT)
        var pending: ByteArray? = null
        try {
            withContext(Dispatchers.Default) {
                val text = when (format) {
                    AccountFormat.JSON -> JsonAccounts.write(accounts)
                    AccountFormat.CSV -> CsvAccounts.write(accounts)
                }
                ensureActive()
                val bytes = text.encodeToByteArray(throwOnInvalidSequence = true)
                pending = bytes
                if (bytes.size > MAX_BYTES) throw TransferFailure(Reason.FILE_SIZE_LIMIT)
            }
            return checkNotNull(pending).also { pending = null }
        } catch (_: CharacterCodingException) {
            invalidFile()
        } finally {
            pending?.fill(0)
        }
    }
}
