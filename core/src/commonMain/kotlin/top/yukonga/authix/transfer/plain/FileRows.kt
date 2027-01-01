package top.yukonga.authix.transfer.plain

import kotlinx.coroutines.ensureActive
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.accounts.AccountCodec
import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.otp.Base32
import top.yukonga.authix.otp.InputFailure
import top.yukonga.authix.otp.MAX_SECRET_BYTES
import top.yukonga.authix.otp.Otp
import top.yukonga.authix.otp.OtpAuthUri
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.plain.FileIssue.Reason
import kotlin.coroutines.CoroutineContext
import kotlin.io.encoding.Base64

/** Only allow known OTP columns. In particular, never look for keys in notes or passwords. */
internal fun fieldKey(raw: String): String = when (raw.trim().lowercase().filterNot { it == '_' || it == '-' || it == ' ' }) {
    "issuer", "service", "provider", "title", "organization", "servicename", "服务", "发行方" -> "issuer"

    "name", "account", "username", "label", "accountname", "loginusername", "email", "user", "账户", "账号", "用户名" -> "name"

    "secret", "key", "loginotp", "logintotp", "totp", "otp", "onetimepassword", "secretkey", "otpsecret", "totpsecret",
    "totpkey", "sharedsecret", "authenticatorkey", "密钥", "一次性密码",
    -> "secret"

    "uri", "url", "otpauth", "otpauthuri", "otpauthurl", "otpuri", "totpuri" -> "uri"

    "algorithm", "algo", "hash", "hashalgorithm", "算法" -> "algorithm"

    "digits", "length", "otpdigits", "位数" -> "digits"

    "period", "interval", "periodseconds", "timeperiod", "timestep", "周期" -> "period"

    "group", "folder", "category", "groupname", "分组" -> "group"

    "type", "otptype" -> "type"

    "counter" -> "counter"

    "encoding", "secretencoding", "keyencoding" -> "encoding"

    else -> ""
}

// Bitwarden uses a numeric item type on Android/JSON and a word in the vault CSV.
internal fun isBitwardenLogin(type: String?): Boolean = type.isNullOrBlank() || type.trim() == "1" || type.trim().equals("login", ignoreCase = true)

private val base64 = Base64.withPadding(Base64.PaddingOption.PRESENT_OPTIONAL)

private fun decodeKey(key: String, encoding: String?): ByteArray {
    // Never guess between encodings: many hex strings are also valid Base32 secrets.
    if (key.length > MAX_SECRET_BYTES * 4) throw InputFailure(InputFailure.Reason.KEY_TOO_LONG)
    val compact = if (key.none(Char::isWhitespace)) key else key.filterNot(Char::isWhitespace)
    val format = encoding?.lowercase()
    if (format == null || format == "base32" || format == "base-32") return Base32.decode(compact)
    return try {
        when (format) {
            "base64", "base-64" -> base64.decode(compact)
            "hex", "hexadecimal", "base16" -> compact.hexToByteArray()
            else -> throw InputFailure(InputFailure.Reason.INVALID_KEY_LENGTH)
        }
    } catch (_: IllegalArgumentException) {
        // The platform decoders may include part of the supplied key in their messages.
        throw InputFailure(InputFailure.Reason.INVALID_KEY_LENGTH)
    }
}

private fun algorithm(value: String) = when (value.trim().uppercase()) {
    "SHA1", "SHA-1", "HMACSHA1" -> Algorithm.SHA1
    "SHA256", "SHA-256", "HMACSHA256" -> Algorithm.SHA256
    "SHA512", "SHA-512", "HMACSHA512" -> Algorithm.SHA512
    else -> throw InputFailure(InputFailure.Reason.UNSUPPORTED_ALGORITHM)
}

// Bitwarden Android HTML-escapes the label before URI encoding. Decode one layer only.
private fun String.unescapeLabel(): String = if ('&' !in this) {
    this
} else {
    replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
}

private fun parseLink(value: String, bitwarden: Boolean): OtpAuthUri.Parts {
    val uri = if (value.startsWith("otpauth://totp?", true)) value.replaceFirst("?", "/?") else value
    val parts = OtpAuthUri.parts(uri)
    if (!bitwarden || '&' !in parts.label) return parts
    val plain = parts.label.unescapeLabel()
    // Authix and iOS use a literal colon delimiter; do not unescape their literal text twice.
    return if (plain == parts.parameters["issuer"] || uri.substringBefore('?').contains("%3A", ignoreCase = true)) {
        OtpAuthUri.Parts(plain, parts.parameters)
    } else {
        parts
    }
}

/** Owns decoded keys until handoff. Rejections retain no original field names or values. */
internal class FileRows(private val accounts: MutableList<Account>, private val context: CoroutineContext) {
    val issues = mutableListOf<FileIssue>()
    var skipped = 0
        private set

    fun skip() {
        context.ensureActive()
        skipped++
    }

    private fun checkLimit() {
        context.ensureActive()
        if (accounts.size + issues.size >= AccountCodec.MAX_COUNT) throw TransferFailure(TransferFailure.Reason.ACCOUNT_FILE_COUNT)
    }

    fun reject(index: Int, reason: Reason = Reason.INVALID) {
        checkLimit()
        issues.add(FileIssue(index, reason))
    }

    fun add(index: Int, fields: Map<String, String>) {
        checkLimit()
        try {
            parse(index, fields)
        } catch (error: InputFailure) {
            val reason = when (error.reason) {
                InputFailure.Reason.KEY_REQUIRED, InputFailure.Reason.LINK_MISSING_KEY -> Reason.MISSING_KEY
                InputFailure.Reason.INVALID_KEY_LENGTH, InputFailure.Reason.KEY_TOO_LONG, InputFailure.Reason.INVALID_BASE32 -> Reason.KEY
                InputFailure.Reason.UNSUPPORTED_ALGORITHM -> Reason.ALGORITHM
                InputFailure.Reason.ACCOUNT_REQUIRED -> Reason.MISSING_NAME
                InputFailure.Reason.INVALID_PERIOD -> Reason.PERIOD
                InputFailure.Reason.INVALID_DIGITS -> Reason.DIGITS
                InputFailure.Reason.UNSUPPORTED_COUNTER, InputFailure.Reason.UNSUPPORTED_LINK -> Reason.TYPE
                InputFailure.Reason.INVALID_GROUP, InputFailure.Reason.NAME_CONTROL_CHARACTER, InputFailure.Reason.NAME_TOO_LONG -> Reason.INVALID
                InputFailure.Reason.DUPLICATE_LINK_PARAMETER -> Reason.CONFLICT
                else -> Reason.URI
            }
            reject(index, reason)
        }
    }

    private fun parse(index: Int, fields: Map<String, String>) {
        fun option(key: String) = fields[key]?.trim()?.takeIf { it.isNotEmpty() }
        if (option("type")?.equals("totp", ignoreCase = true) == false || option("counter") != null) return reject(index, Reason.TYPE)
        val raw = option("secret")
        val uri = option("uri")
        if (raw != null && uri != null && uri != raw && uri.startsWith("otpauth://", true)) return reject(index, Reason.CONFLICT)
        val value = raw ?: uri ?: return reject(index, Reason.MISSING_KEY)
        val link = when {
            value.startsWith("otpauth://", true) -> parseLink(value, fields["bitwarden"] == "true")
            value.startsWith("steam://", true) -> return reject(index, Reason.TYPE)
            raw == null || "://" in value -> return reject(index, Reason.URI)
            else -> null
        }
        val params = link?.parameters.orEmpty()
        val key = if (link == null) value else params["secret"] ?: return reject(index, Reason.MISSING_KEY)
        val account = fields["name"].orEmpty()
        val title = fields["issuer"].orEmpty()
        val label = link?.label.orEmpty()
        val prefix = label.substringBefore(':', "")
        val queryIssuer = params["issuer"]?.takeIf(String::isNotBlank)
        // Some apps encode query spaces as '+'. Preserve literal pluses unless the path disambiguates them.
        val service = when {
            prefix.isEmpty() || queryIssuer == null || queryIssuer == prefix -> queryIssuer
            queryIssuer.replace('+', ' ') == prefix -> prefix
            else -> return reject(index, Reason.CONFLICT)
        }
        val user = if (':' in label) label.substringAfter(':').trimStart(' ') else label
        val name = when {
            user.isNotBlank() && (user != service || account.isBlank()) -> user
            account.isNotBlank() -> account
            link != null -> service ?: prefix.ifBlank { title }
            title.isNotBlank() -> title
            else -> return reject(index, Reason.MISSING_NAME)
        }
        val issuer = service ?: prefix.ifBlank { if (title == name && (link != null || account.isBlank())) "" else title }
        val algo = option("algorithm")?.let(::algorithm)
        val hash = params["algorithm"]?.let(::algorithm) ?: algo ?: Algorithm.SHA1
        val columnDigits = option("digits")
        val columnPeriod = option("period")
        val digits = (params["digits"] ?: columnDigits ?: "6").toIntOrNull() ?: return reject(index, Reason.DIGITS)
        val period = (params["period"] ?: columnPeriod ?: "30").toIntOrNull() ?: return reject(index, Reason.PERIOD)
        if ((algo != null && algo != hash) || (columnDigits != null && columnDigits.toIntOrNull() != digits) ||
            (columnPeriod != null && columnPeriod.toIntOrNull() != period)
        ) {
            return reject(index, Reason.CONFLICT)
        }
        val encoding = option("encoding")
        if (link != null && encoding != null && !encoding.equals("base32", true)) return reject(index, Reason.CONFLICT)
        val secret = decodeKey(key, encoding)
        try {
            val otp = Otp(issuer, name, secret, hash, digits, period)
            accounts.add(Account(otp, fields["group"].orEmpty()))
        } catch (failure: InputFailure) {
            secret.fill(0)
            throw failure
        }
    }
}
