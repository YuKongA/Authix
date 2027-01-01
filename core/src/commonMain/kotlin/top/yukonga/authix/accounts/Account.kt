package top.yukonga.authix.accounts

import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.crypto.Crypto
import top.yukonga.authix.otp.Base32
import top.yukonga.authix.otp.InputFailure
import top.yukonga.authix.otp.InputFailure.Reason
import top.yukonga.authix.otp.Otp
import top.yukonga.authix.otp.codeAt
import top.yukonga.authix.otp.requireInput

class Account(val otp: Otp, val group: String = "", val id: String = Crypto.random(16).toHexString()) {
    init {
        requireInput(group.length <= 128 && group.none { it.isISOControl() }, Reason.INVALID_GROUP)
    }

    fun matches(query: String, selectedGroup: String?) = (selectedGroup == null || selectedGroup == group) &&
        (otp.name.contains(query, ignoreCase = true) || otp.issuer.contains(query, ignoreCase = true))

    fun clear() = otp.secret.fill(0)

    companion object {
        fun manual(
            previous: Account?,
            issuer: String,
            name: String,
            secret: String,
            group: String,
            algorithm: Algorithm,
            digits: Int,
            period: String,
        ): Account {
            val seconds = period.toIntOrNull()
            if (seconds == null || seconds <= 0 || !period.all { it in '0'..'9' }) throw InputFailure(Reason.INVALID_PERIOD)
            val bytes = if (previous != null && secret.isEmpty()) {
                previous.otp.secret.copyOf()
            } else {
                Base32.decode(secret.filterNot { it == ' ' })
            }
            return try {
                val otp = Otp(issuer.trim(), name.trim(), bytes, algorithm, digits, seconds)
                if (previous == null) Account(otp, group.trim()) else Account(otp, group.trim(), previous.id)
            } catch (failure: IllegalArgumentException) {
                bytes.fill(0)
                throw failure
            }
        }
    }
}

suspend fun Account.currentCode(now: () -> Long): String {
    var at = now()
    while (true) {
        val code = otp.codeAt(at)
        val after = now()
        if (at / 1000 / otp.period == after / 1000 / otp.period) return code
        at = after
    }
}

fun List<Account>.move(from: Int, to: Int): List<Account> = toMutableList().apply { add(to, removeAt(from)) }
