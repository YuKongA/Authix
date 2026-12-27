package top.yukonga.authix.otp

object Base32 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    private const val INVALID = "密钥不是有效的 Base32 编码"
    private const val MAX_PADDED_LENGTH = (MAX_SECRET_BYTES + 4) / 5 * 8

    fun decode(value: String): ByteArray {
        require(value.isNotEmpty()) { "请输入密钥" }
        require(value.length <= MAX_PADDED_LENGTH) { "密钥不能超过 1024 字节" }
        val symbols = value.indexOf('=').let { if (it < 0) value.length else it }
        val size = symbols * 5 / 8
        require(size in 1..MAX_SECRET_BYTES && symbols == (size * 8 + 4) / 5) { INVALID }
        if (symbols != value.length) {
            require(value.length == (size + 4) / 5 * 8) { INVALID }
            for (i in symbols until value.length) require(value[i] == '=') { INVALID }
        }

        val bytes = ByteArray(size)
        var buffer = 0
        var bits = 0
        var index = 0
        try {
            for (i in 0 until symbols) {
                val digit = when (val c = value[i]) {
                    in 'A'..'Z' -> c - 'A'
                    in 'a'..'z' -> c - 'a'
                    in '2'..'7' -> c - '2' + 26
                    else -> throw IllegalArgumentException(INVALID)
                }
                buffer = (buffer shl 5) or digit
                bits += 5
                if (bits >= 8) {
                    bits -= 8
                    bytes[index++] = (buffer ushr bits).toByte()
                }
            }
            // Unused low bits must be zero, even without '=' padding.
            require((buffer and ((1 shl bits) - 1)) == 0) { INVALID }
            return bytes
        } catch (e: IllegalArgumentException) {
            bytes.fill(0)
            throw e
        }
    }

    fun encode(bytes: ByteArray): String {
        require(bytes.size in 1..MAX_SECRET_BYTES) { "密钥长度须为 1 至 1024 字节" }
        return buildString((bytes.size * 8 + 4) / 5) {
            var buffer = 0
            var bits = 0
            for (byte in bytes) {
                buffer = (buffer shl 8) or (byte.toInt() and 0xff)
                bits += 8
                while (bits >= 5) {
                    bits -= 5
                    append(ALPHABET[(buffer ushr bits) and 31])
                }
            }
            if (bits > 0) append(ALPHABET[(buffer shl (5 - bits)) and 31])
        }
    }
}
