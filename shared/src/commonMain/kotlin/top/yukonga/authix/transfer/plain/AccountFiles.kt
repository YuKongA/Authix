package top.yukonga.authix.transfer.plain

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.accounts.AccountCodec
import top.yukonga.authix.otp.InputFailure
import top.yukonga.authix.otp.OtpAuthUri
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason

enum class AccountFormat { JSON, CSV, TXT }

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

internal fun exportTitle(account: Account): String = account.otp.issuer.ifBlank { account.otp.name }

internal fun portableUri(account: Account): String = try {
    OtpAuthUri.encode(account.otp)
} catch (_: InputFailure) {
    throw TransferFailure(Reason.ACCOUNT_FILE_LABEL)
}

object AccountFiles {
    const val MAX_BYTES = 16 * 1024 * 1024

    /** A malformed container fails as a whole. Invalid tokens are isolated in the preview. */
    internal suspend fun decode(data: ByteArray): DecodedAccounts {
        if (data.size > MAX_BYTES) throw TransferFailure(Reason.FILE_SIZE_LIMIT)
        if (data.size >= 16 && data.decodeToString(0, 16).equals("AuthenticatorPro", ignoreCase = true)) {
            throw TransferFailure(Reason.ACCOUNT_FILE_ENCRYPTED)
        }
        val accounts = mutableListOf<Account>()
        var delivered = false
        try {
            val result = withContext(Dispatchers.Default) {
                val text = decodeAccountText(data)
                val rows = FileRows(accounts, coroutineContext)
                val format = detect(text)
                when (format) {
                    AccountFormat.JSON -> JsonAccounts.read(text, rows)
                    AccountFormat.CSV -> CsvAccounts.read(text, rows)
                    AccountFormat.TXT -> text.lineSequence().forEachIndexed { i, line ->
                        val value = line.trim()
                        if (value.isNotEmpty() && !value.startsWith('#')) rows.add(i + 1, mapOf("uri" to value))
                    }
                }
                if (accounts.isEmpty() && rows.issues.isEmpty()) throw TransferFailure(Reason.ACCOUNT_FILE_EMPTY)
                DecodedAccounts(format, accounts, rows.issues, rows.skipped)
            }
            delivered = true
            return result
        } catch (_: CharacterCodingException) {
            invalidFile()
        } finally {
            if (!delivered) accounts.forEach(Account::clear)
        }
    }

    private fun detect(text: String): AccountFormat {
        val first = text.indexOfFirst { !it.isWhitespace() }
        if (first == -1) throw TransferFailure(Reason.ACCOUNT_FILE_EMPTY)
        if (text[first] == '[' || text[first] == '{') return AccountFormat.JSON
        if (text[first] == '"' && text.indexOf('"', first + 1) == text.indexOfLast { !it.isWhitespace() }) {
            return AccountFormat.JSON
        }
        // A bad first link must not make the remaining links look like a CSV file.
        for (line in text.lineSequence()) {
            val value = line.trimStart()
            if (value.startsWith("otpauth://", true) || value.startsWith("steam://", true)) return AccountFormat.TXT
            if (value.isNotEmpty() && !value.startsWith('#') && value.any { it == ',' || it == ';' || it == '\t' }) break
        }
        return AccountFormat.CSV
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
                    AccountFormat.TXT -> accounts.joinToString("\n", transform = ::portableUri)
                }
                ensureActive()
                if (text.length > MAX_BYTES) throw TransferFailure(Reason.FILE_SIZE_LIMIT)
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
