package top.yukonga.authix.otp

import top.yukonga.authix.crypto.Algorithm

object OtpAuthUri {
    private const val PREFIX = "otpauth://totp/"
    private const val HEX = "0123456789ABCDEF"
    private const val INVALID_ENCODING = "验证器链接的百分号编码或 UTF-8 编码无效"
    private const val INVALID_PERIOD = "验证码周期须为正整数秒"

    fun parse(value: String): Otp {
        // Allow a fully escaped issuer (twice), account name and maximum-length secret.
        require(value.length <= 20 * 1024) { "验证器链接过长" }
        require(value.startsWith(PREFIX, ignoreCase = true)) { "仅支持 otpauth://totp/ 格式的验证器链接" }
        require('#' !in value && value.none { it.isISOControl() }) { "验证器链接格式无效" }
        val query = value.indexOf('?')
        require(query >= 0) { "验证器链接缺少密钥" }
        val path = value.substring(PREFIX.length, query)
        require('/' !in path) { "验证器链接的账户路径无效" }
        val label = decode(path)
        val colon = label.indexOf(':')
        require(colon != 0 && colon == label.lastIndexOf(':')) { "服务和账户名称之间只能有一个冒号" }
        val prefix = if (colon < 0) null else label.substring(0, colon)
        val name = if (colon < 0) label else label.substring(colon + 1).trimStart(' ')

        val params = parameters(value, query + 1)
        val issuer = params["issuer"] ?: prefix.orEmpty()
        require(':' !in issuer) { "服务名称不能包含冒号" }
        require(prefix == null || prefix == issuer) { "验证器链接中的服务名称不一致" }
        val algorithm = when (params["algorithm"]?.lowercase()) {
            null, "sha1" -> Algorithm.SHA1
            "sha256" -> Algorithm.SHA256
            "sha512" -> Algorithm.SHA512
            else -> throw IllegalArgumentException("仅支持 SHA1、SHA256 或 SHA512 算法")
        }
        val digits = when (params["digits"]) {
            null, "6" -> 6
            "8" -> 8
            else -> throw IllegalArgumentException("验证码只能是 6 位或 8 位")
        }
        val period = params["period"]?.let { text ->
            require(text.all { it in '0'..'9' }) { INVALID_PERIOD }
            text.toIntOrNull() ?: throw IllegalArgumentException(INVALID_PERIOD)
        } ?: 30
        val secret = Base32.decode(requireNotNull(params["secret"]) { "验证器链接缺少密钥" })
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
            require(equals in (pos + 1) until end) { "验证器链接的参数格式无效" }
            val key = decode(value.substring(pos, equals)).lowercase()
            val argument = decode(value.substring(equals + 1, end))
            when (key) {
                "counter" -> throw IllegalArgumentException("不支持基于计数器的验证码")
                "secret", "issuer", "algorithm", "digits", "period" -> {
                    require(params.put(key, argument) == null) { "验证器链接包含重复参数" }
                }
            }
            if (end == value.length) return params
            pos = end + 1
        }
    }

    fun encode(otp: Otp): String {
        require(':' !in otp.issuer && ':' !in otp.name) { "服务或账户名称含有冒号，无法导出标准二维码" }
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
        throw IllegalArgumentException(INVALID_ENCODING)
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
                    require(src + 1 < bytes.size) { INVALID_ENCODING }
                    bytes[dst++] = (hex(bytes[src]) * 16 + hex(bytes[src + 1])).toByte()
                    src += 2
                } else {
                    bytes[dst++] = byte
                }
            }
            bytes.decodeToString(endIndex = dst, throwOnInvalidSequence = true)
        } catch (_: CharacterCodingException) {
            throw IllegalArgumentException(INVALID_ENCODING)
        } finally {
            bytes.fill(0)
        }
    }

    private fun hex(byte: Byte): Int = byte.toInt().toChar().digitToIntOrNull(16)
        ?: throw IllegalArgumentException(INVALID_ENCODING)
}
