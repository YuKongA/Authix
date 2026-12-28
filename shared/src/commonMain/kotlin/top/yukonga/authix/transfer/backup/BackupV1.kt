package top.yukonga.authix.transfer.backup

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.accounts.AccountCodec
import top.yukonga.authix.accounts.InvalidAccounts
import top.yukonga.authix.crypto.Crypto
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.vault.useKey

/**
 * AUTHIXB + v1 | PBKDF2 iterations (u32 BE) | sealed size (u32 BE) | 16-byte salt |
 * AES-GCM nonce, ciphertext and tag. The entire 32-byte header is associated data.
 * Only the ordered AccountCodec payload crosses devices, never a vault envelope.
 */
object BackupV1 {
    private val format = "AUTHIXB\u0001".encodeToByteArray()
    private const val SALT_OFFSET = 16
    private const val SALT_SIZE = 16
    private const val HEADER_SIZE = SALT_OFFSET + SALT_SIZE
    private const val MIN_BYTES = HEADER_SIZE + Crypto.OVERHEAD + 8 // Empty account list
    const val MAX_BYTES = HEADER_SIZE + Crypto.OVERHEAD + AccountCodec.MAX_BYTES

    private const val INVALID = "备份文件已损坏或格式不受支持，请检查文件。"
    private const val ENCRYPT = "无法加密备份，请检查备份口令后重试。"
    private const val DECRYPT = "备份口令不正确或文件已损坏，请检查后重试。"

    suspend fun encode(accounts: List<Account>, password: String): ByteArray = withContext(Dispatchers.Default) {
        val payload = encodeAccounts(accounts)
        try {
            val salt = crypto(ENCRYPT) { Crypto.random(SALT_SIZE) }
            val header = header(payload.size + Crypto.OVERHEAD, salt)
            val sealed = crypto(ENCRYPT) {
                Crypto.derive(password, salt).useKey { key ->
                    ensureActive()
                    Crypto.seal(key, payload, header)
                }
            }
            ensureActive()
            header + sealed
        } finally {
            payload.fill(0)
        }
    }

    suspend fun decode(data: ByteArray, password: String): List<Account> {
        // Cancellation on the dispatcher hop must not abandon decoded secrets.
        var unclaimed: List<Account>? = null
        try {
            withContext(Dispatchers.Default) {
                if (data.size !in MIN_BYTES..MAX_BYTES) throw TransferFailure(INVALID)
                val salt = data.copyOfRange(SALT_OFFSET, HEADER_SIZE)
                // Reconstruct the only legal header from the actual size and fixed v1
                // cost. Never use file-supplied lengths or work factors for allocation/KDF.
                val header = header(data.size - HEADER_SIZE, salt)
                if (header.indices.any { data[it] != header[it] }) throw TransferFailure(INVALID)
                val payload = crypto(DECRYPT) {
                    Crypto.derive(password, salt).useKey { key ->
                        ensureActive()
                        Crypto.open(key, data.copyOfRange(HEADER_SIZE, data.size), header)
                    }
                }
                try {
                    ensureActive()
                    unclaimed = AccountCodec.decode(payload)
                } catch (_: InvalidAccounts) {
                    throw TransferFailure(INVALID)
                } finally {
                    payload.fill(0)
                }
            }
            currentCoroutineContext().ensureActive()
            return checkNotNull(unclaimed).also { unclaimed = null }
        } finally {
            unclaimed?.forEach(Account::clear)
        }
    }

    private fun header(sealedSize: Int, salt: ByteArray) = ByteArray(HEADER_SIZE).also { bytes ->
        format.copyInto(bytes)
        for (i in 0 until Int.SIZE_BYTES) {
            val shift = 24 - 8 * i
            bytes[8 + i] = (Crypto.ITERATIONS ushr shift).toByte()
            bytes[12 + i] = (sealedSize ushr shift).toByte()
        }
        salt.copyInto(bytes, SALT_OFFSET)
    }

    private fun encodeAccounts(accounts: List<Account>): ByteArray {
        // AccountCodec writes IDs as 16 raw bytes and rejects duplicates on read.
        // Don't produce a backup that cannot round-trip those IDs.
        if (accounts.size > AccountCodec.MAX_COUNT) {
            throw TransferFailure("备份最多包含 ${AccountCodec.MAX_COUNT} 个账户，请减少账户数量后重试。")
        }
        val ids = mutableSetOf<String>()
        for (account in accounts) {
            val id = account.id
            if (id.length != 32 || id.any { it !in '0'..'9' && it !in 'a'..'f' } || !ids.add(id)) {
                throw TransferFailure("账户标识重复或格式无效。请检查来源，或逐个迁出账户。")
            }
        }
        return try {
            AccountCodec.encode(accounts)
        } catch (_: InvalidAccounts) {
            throw TransferFailure("账户数据超出备份容量，请减少账户数量或缩短账户信息后重试。")
        }
    }

    private inline fun <T> crypto(message: String, operation: () -> T): T = try {
        operation()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        throw TransferFailure(message)
    }
}
