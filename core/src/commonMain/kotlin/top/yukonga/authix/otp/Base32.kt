package top.yukonga.authix.otp

import top.yukonga.authix.otp.InputFailure.Reason

object Base32 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    private const val MAX_PADDED_LENGTH = (MAX_SECRET_BYTES + 4) / 5 * 8

    fun decode(value: String): ByteArray {
        requireInput(value.isNotEmpty(), Reason.KEY_REQUIRED)
        requireInput(value.length <= MAX_PADDED_LENGTH, Reason.KEY_TOO_LONG)
        val symbols = value.indexOf('=').let { if (it < 0) value.length else it }
        val size = symbols * 5 / 8
        requireInput(size in 1..MAX_SECRET_BYTES && symbols == (size * 8 + 4) / 5, Reason.INVALID_BASE32)
        if (symbols != value.length) {
            requireInput(value.length == (size + 4) / 5 * 8, Reason.INVALID_BASE32)
            for (i in symbols until value.length) requireInput(value[i] == '=', Reason.INVALID_BASE32)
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
                    else -> throw InputFailure(Reason.INVALID_BASE32)
                }
                buffer = (buffer shl 5) or digit
                bits += 5
                if (bits >= 8) {
                    bits -= 8
                    bytes[index++] = (buffer ushr bits).toByte()
                }
            }
            // Unused low bits must be zero, even without '=' padding.
            requireInput((buffer and ((1 shl bits) - 1)) == 0, Reason.INVALID_BASE32)
            return bytes
        } catch (e: IllegalArgumentException) {
            bytes.fill(0)
            throw e
        }
    }

    fun encode(bytes: ByteArray): String {
        requireInput(bytes.size in 1..MAX_SECRET_BYTES, Reason.INVALID_KEY_LENGTH)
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
