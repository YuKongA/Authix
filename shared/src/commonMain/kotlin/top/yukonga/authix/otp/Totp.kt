package top.yukonga.authix.otp

import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.crypto.Crypto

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
        require(name.isNotBlank()) { "请输入账户名称" }
        require(issuer.length <= 512 && name.length <= 512) { "服务和账户名称各不能超过 512 个字符" }
        require(issuer.none { it.isISOControl() } && name.none { it.isISOControl() }) {
            "服务和账户名称不能包含控制字符"
        }
        require(secret.size in 1..MAX_SECRET_BYTES) { "密钥长度须为 1 至 1024 字节" }
        require(digits == 6 || digits == 8) { "验证码只能是 6 位或 8 位" }
        require(period > 0) { "验证码周期须为正整数秒" }
    }

    override fun toString(): String = "Otp"
}

private fun unixSeconds(epochMillis: Long): Long {
    require(epochMillis >= 0) { "系统时间早于 1970 年，请校准时间" }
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
