package top.yukonga.authix.otp

import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.otp.InputFailure.Reason

object OtpAuthUri {
    private const val PREFIX = "otpauth://totp/"
    private const val HEX = "0123456789ABCDEF"

    internal class Parts(val label: String, val parameters: Map<String, String>)

    // File importers may also have a separate username. Decode percent escapes and check
    // duplicate parameters here, before applying the source-specific label rules.
    internal fun parts(value: String): Parts {
        // Allow a fully escaped issuer (twice), account name and maximum-length secret.
        requireInput(value.length <= 20 * 1024, Reason.LINK_TOO_LONG)
        requireInput(value.startsWith(PREFIX, ignoreCase = true), Reason.UNSUPPORTED_LINK)
        requireInput('#' !in value && value.none { it.isISOControl() }, Reason.INVALID_LINK)
        val query = value.indexOf('?')
        requireInput(query >= 0, Reason.LINK_MISSING_KEY)
        val path = value.substring(PREFIX.length, query)
        requireInput('/' !in path, Reason.INVALID_LINK_PATH)
        return Parts(decode(path), parameters(value, query + 1))
    }

    fun parse(value: String): Otp {
        val parts = parts(value)
        val label = parts.label
        val colon = label.indexOf(':')
        requireInput(colon != 0 && colon == label.lastIndexOf(':'), Reason.INVALID_LABEL_SEPARATOR)
        val prefix = if (colon < 0) null else label.substring(0, colon)
        val name = if (colon < 0) label else label.substring(colon + 1).trimStart(' ')

        val params = parts.parameters
        val issuer = params["issuer"] ?: prefix.orEmpty()
        requireInput(':' !in issuer, Reason.SERVICE_CONTAINS_COLON)
        requireInput(prefix == null || prefix == issuer, Reason.SERVICE_MISMATCH)
        val algorithm = when (params["algorithm"]?.lowercase()) {
            null, "sha1" -> Algorithm.SHA1
            "sha256" -> Algorithm.SHA256
            "sha512" -> Algorithm.SHA512
            else -> throw InputFailure(Reason.UNSUPPORTED_ALGORITHM)
        }
        val digits = when (params["digits"]) {
            null, "6" -> 6
            "8" -> 8
            else -> throw InputFailure(Reason.INVALID_DIGITS)
        }
        val period = params["period"]?.let { text ->
            requireInput(text.all { it in '0'..'9' }, Reason.INVALID_PERIOD)
            text.toIntOrNull() ?: throw InputFailure(Reason.INVALID_PERIOD)
        } ?: 30
        val secret = Base32.decode(params["secret"] ?: throw InputFailure(Reason.LINK_MISSING_KEY))
        return try {
            Otp(issuer, name, secret, algorithm, digits, period)
        } catch (e: IllegalArgumentException) {
            secret.fill(0)
            throw e
        }
    }

    private fun parameters(value: String, start: Int): Map<String, String> {
        val params = mutableMapOf<String, String>()
        var pos = start
        while (true) {
            val end = value.indexOf('&', pos).let { if (it < 0) value.length else it }
            val equals = value.indexOf('=', pos)
            requireInput(equals in (pos + 1) until end, Reason.INVALID_LINK_PARAMETER)
            val key = decode(value.substring(pos, equals)).lowercase()
            val argument = decode(value.substring(equals + 1, end))
            when (key) {
                "counter" -> throw InputFailure(Reason.UNSUPPORTED_COUNTER)

                "secret", "issuer", "algorithm", "digits", "period" -> {
                    requireInput(params.put(key, argument) == null, Reason.DUPLICATE_LINK_PARAMETER)
                }
            }
            if (end == value.length) return params
            pos = end + 1
        }
    }

    fun encode(otp: Otp): String {
        requireInput(':' !in otp.issuer && ':' !in otp.name, Reason.EXPORT_NAME_CONTAINS_COLON)
        val issuer = escape(otp.issuer)
        return buildString {
            append(PREFIX)
            // Spaces after ':' are separators, not part of the account name.
            if (issuer.isNotEmpty() && !otp.name.startsWith(' ')) append(issuer).append(':')
            append(escape(otp.name))
            append("?secret=").append(Base32.encode(otp.secret))
            if (issuer.isNotEmpty()) append("&issuer=").append(issuer)
            append("&algorithm=").append(otp.algorithm.name)
            append("&digits=").append(otp.digits)
            append("&period=").append(otp.period)
        }
    }

    private fun utf8(value: String): ByteArray = try {
        value.encodeToByteArray(throwOnInvalidSequence = true)
    } catch (_: CharacterCodingException) {
        throw InputFailure(Reason.INVALID_LINK_ENCODING)
    }

    private fun escape(value: String): String {
        val bytes = utf8(value)
        return try {
            buildString {
                for (byte in bytes) {
                    val n = byte.toInt() and 0xff
                    when (val c = n.toChar()) {
                        in 'a'..'z', in 'A'..'Z', in '0'..'9', '-', '.', '_', '~' -> append(c)
                        else -> append('%').append(HEX[n ushr 4]).append(HEX[n and 15])
                    }
                }
            }
        } finally {
            bytes.fill(0)
        }
    }

    private fun decode(value: String): String {
        if (value.none { it == '%' || it.isSurrogate() }) return value
        val bytes = utf8(value)
        return try {
            var src = 0
            var dst = 0
            while (src < bytes.size) {
                val byte = bytes[src++]
                if (byte == '%'.code.toByte()) {
                    requireInput(src + 1 < bytes.size, Reason.INVALID_LINK_ENCODING)
                    bytes[dst++] = (hex(bytes[src]) * 16 + hex(bytes[src + 1])).toByte()
                    src += 2
                } else {
                    bytes[dst++] = byte
                }
            }
            bytes.decodeToString(endIndex = dst, throwOnInvalidSequence = true)
        } catch (_: CharacterCodingException) {
            throw InputFailure(Reason.INVALID_LINK_ENCODING)
        } finally {
            bytes.fill(0)
        }
    }

    private fun hex(byte: Byte): Int = byte.toInt().toChar().digitToIntOrNull(16)
        ?: throw InputFailure(Reason.INVALID_LINK_ENCODING)
}
