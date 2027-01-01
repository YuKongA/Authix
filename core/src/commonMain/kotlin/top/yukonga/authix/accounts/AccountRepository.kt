package top.yukonga.authix.accounts

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.otp.Otp
import top.yukonga.authix.vault.VaultAccess
import top.yukonga.authix.vault.VaultStore

class InvalidAccounts(val reason: Reason = Reason.FORMAT) : Exception() {
    enum class Reason { FORMAT, COUNT, SIZE }
}

/** Ordered v1 records. No string representation of a secret is needed, even during backup. */
object AccountCodec {
    const val MAX_BYTES = 8 * 1024 * 1024
    const val MAX_COUNT = 4096

    fun encode(accounts: List<Account>): ByteArray {
        if (accounts.size > MAX_COUNT) throw InvalidAccounts(InvalidAccounts.Reason.COUNT)
        // Pre-encode labels once, then write the secret directly into the final buffer.
        val labels = accounts.map { listOf(it.otp.issuer, it.otp.name, it.group).map(String::encodeToByteArray) }
        var size = 8
        accounts.forEachIndexed { index, account ->
            size += 16 + 3 * 4 + 4 + account.otp.secret.size + 3 * 4 + labels[index].sumOf { it.size }
        }
        if (size > MAX_BYTES) throw InvalidAccounts(InvalidAccounts.Reason.SIZE)
        val bytes = ByteArray(size)
        var offset = 0
        fun number(value: Int) {
            for (shift in 24 downTo 0 step 8) bytes[offset++] = (value ushr shift).toByte()
        }
        fun field(value: ByteArray) {
            number(value.size)
            value.copyInto(bytes, offset)
            offset += value.size
        }
        number(1)
        number(accounts.size)
        accounts.forEachIndexed { i, account ->
            account.id.hexToByteArray().copyInto(bytes, offset)
            offset += 16
            labels[i].forEach(::field)
            field(account.otp.secret)
            number(
                when (account.otp.algorithm) {
                    Algorithm.SHA1 -> 1
                    Algorithm.SHA256 -> 2
                    Algorithm.SHA512 -> 3
                },
            )
            number(account.otp.digits)
            number(account.otp.period)
        }
        return bytes
    }

    fun decode(bytes: ByteArray): List<Account> {
        if (bytes.size !in 8..MAX_BYTES) throw InvalidAccounts()
        var offset = 0
        fun take(count: Int): Int {
            if (count !in 0..bytes.size - offset) throw InvalidAccounts()
            val start = offset
            offset += count
            return start
        }
        fun number(): Int {
            val pos = take(4)
            var n = 0
            for (i in pos until pos + 4) n = (n shl 8) or (bytes[i].toInt() and 255)
            return n
        }
        fun label(): String {
            val length = number()
            if (length !in 0..1536) throw InvalidAccounts()
            return bytes.decodeToString(take(length), offset, throwOnInvalidSequence = true)
        }
        if (number() != 1) throw InvalidAccounts()
        val count = number()
        if (count !in 0..MAX_COUNT) throw InvalidAccounts()
        val result = ArrayList<Account>(count)
        val ids = mutableSetOf<String>()
        var done = false
        try {
            repeat(count) {
                val id = bytes.toHexString(take(16), offset)
                if (!ids.add(id)) throw InvalidAccounts()
                val issuer = label()
                val name = label()
                val group = label()
                val length = number()
                if (length !in 1..1024) throw InvalidAccounts()
                val start = take(length)
                val algorithm = when (number()) {
                    1 -> Algorithm.SHA1
                    2 -> Algorithm.SHA256
                    3 -> Algorithm.SHA512
                    else -> throw InvalidAccounts()
                }
                val digits = number()
                val period = number()
                val secret = bytes.copyOfRange(start, start + length)
                try {
                    result.add(Account(Otp(issuer, name, secret, algorithm, digits, period), group, id))
                } catch (_: IllegalArgumentException) {
                    secret.fill(0)
                    throw InvalidAccounts()
                }
            }
            if (offset != bytes.size) throw InvalidAccounts()
            done = true
            return result
        } catch (_: CharacterCodingException) {
            throw InvalidAccounts()
        } finally {
            if (!done) result.forEach(Account::clear)
        }
    }
}

class AccountRepository(private val store: VaultStore) {
    suspend fun save(accounts: List<Account>, createWith: VaultAccess? = null) = withContext(Dispatchers.Default) {
        val payload = AccountCodec.encode(accounts)
        try {
            if (createWith == null) store.save(payload) else store.create(createWith, payload)
        } finally {
            payload.fill(0)
        }
    }

    suspend fun read(payload: ByteArray): List<Account> {
        var unclaimed: List<Account>? = null
        try {
            withContext(Dispatchers.Default) { unclaimed = AccountCodec.decode(payload) }
            return checkNotNull(unclaimed).also { unclaimed = null }
        } finally {
            unclaimed?.forEach(Account::clear)
            payload.fill(0)
        }
    }
}
