package top.yukonga.authix.otp

import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.crypto.Crypto
import top.yukonga.authix.otp.InputFailure.Reason

internal const val MAX_SECRET_BYTES = 1024

class Otp(
    val issuer: String,
    val name: String,
    val secret: ByteArray,
    val algorithm: Algorithm = Algorithm.SHA1,
    val digits: Int = 6,
    val period: Int = 30,
) {
    init {
        requireInput(name.isNotBlank(), Reason.ACCOUNT_REQUIRED)
        requireInput(issuer.length <= 512 && name.length <= 512, Reason.NAME_TOO_LONG)
        requireInput(issuer.none { it.isISOControl() } && name.none { it.isISOControl() }, Reason.NAME_CONTROL_CHARACTER)
        requireInput(secret.size in 1..MAX_SECRET_BYTES, Reason.INVALID_KEY_LENGTH)
        requireInput(digits == 6 || digits == 8, Reason.INVALID_DIGITS)
        requireInput(period > 0, Reason.INVALID_PERIOD)
    }

    override fun toString(): String = "Otp"
}

private fun unixSeconds(epochMillis: Long): Long {
    requireInput(epochMillis >= 0, Reason.CLOCK_BEFORE_EPOCH)
    return epochMillis / 1000
}

fun Otp.remainingSeconds(epochMillis: Long): Int = period - (unixSeconds(epochMillis) % period).toInt()

suspend fun Otp.codeAt(epochMillis: Long): String {
    val counter = unixSeconds(epochMillis) / period
    val message = ByteArray(8) { (counter ushr (56 - 8 * it)).toByte() }
    val mac = Crypto.mac(algorithm, secret, message)
    return try {
        // RFC 6238: truncate at the offset given by the final nibble of the selected HMAC.
        val offset = mac.last().toInt() and 0x0f
        var number = mac[offset].toInt() and 0x7f
        for (i in 1..3) number = (number shl 8) or (mac[offset + i].toInt() and 0xff)
        val modulus = if (digits == 6) 1_000_000 else 100_000_000
        (number % modulus).toString().padStart(digits, '0')
    } finally {
        mac.fill(0)
    }
}
