package top.yukonga.authix.transfer.plain

import top.yukonga.authix.accounts.Account
import top.yukonga.authix.transfer.plain.FileIssue.Reason

internal object CsvAccounts {
    private const val HEADER = "folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp"
    private const val MAX_FIELD = 20 * 1024
    private val android = listOf("folder", "favorite", "type", "name", "login_uri", "login_totp")
    private val positional = listOf("issuer", "name", "secret", "algorithm", "digits", "period", "group")
    private val textFields = listOf("issuer", "name", "group")

    // Distinguish a spreadsheet guard from a literal apostrophe, even for folders (not in the URI).
    private const val GUARD = "'\u200B"

    private fun unsafe(first: Char) = first.isWhitespace() || first in "'=+-@＝＋－＠\uFEFF\u200B"

    fun write(accounts: List<Account>): String = buildString {
        fun textCell(value: String) {
            if (value.isEmpty()) return
            append('"')
            if (unsafe(value[0])) append(GUARD)
            for (c in value) {
                if (c == '"') append('"')
                append(c)
            }
            append('"')
        }

        append(HEADER).append("\r\n")
        for (account in accounts) {
            textCell(account.group)
            append(",,login,")
            textCell(exportTitle(account))
            append(",,,0,,")
            textCell(account.otp.name)
            append(",,").append(portableUri(account)).append("\r\n")
        }
    }

    fun read(text: String, rows: FileRows) {
        val reader = Reader(text)
        val header = header(reader, rows)
        while (reader.hasRow()) {
            if (header.android) readAndroid(reader, rows) else readRow(reader, header, rows)
        }
    }

    private class Column(val index: Int, val key: String)

    private class Header(
        val width: Int,
        val columns: List<Column>,
        val bitwarden: Boolean = false,
        val vault: Boolean = false,
        val android: Boolean = false,
    )

    private val shortAndroid = Header(
        android.size,
        listOf(
            Column(0, "group"),
            Column(2, "type"),
            Column(3, "issuer"),
            Column(5, "secret"),
        ),
        bitwarden = true,
        vault = true,
    )

    private fun header(reader: Reader, rows: FileRows): Header {
        val line = reader.line
        val first = mutableListOf<String>()
        val names = mutableListOf<Column>()
        var width = 0
        var password = false
        var oversized = false
        do {
            // Only the first seven cells could be positional data; never retain a whole wide record.
            val value = reader.field(if (width < positional.size) MAX_FIELD else 64)
            if (width < positional.size) {
                if (value == null) oversized = true
                first.add(value.orEmpty())
            }
            if (value != null && value.length <= 64) {
                val raw = value.trim().lowercase()
                if (raw == "password" || raw == "login_password" || raw == "passwd" || raw == "pwd") password = true
                if (raw == "login_uri" || fieldKey(raw).isNotEmpty()) {
                    if (names.size >= 32) invalidFile()
                    names.add(Column(width, raw))
                }
            }
            width++
        } while (reader.more())

        if (width == android.size && android.indices.all { android[it].equals(first[it].trim(), ignoreCase = true) }) {
            return Header(width, emptyList(), android = true)
        }
        fun has(raw: String) = names.any { it.key == raw }
        val bitwarden = has("login_totp") && (has("name") || has("login_username") || has("login_uri"))
        val vault = bitwarden || password || (has("title") && has("username") && has("one-time password"))
        val columns = mutableListOf<Column>()
        for (column in names) {
            val raw = column.key
            val key = when {
                bitwarden -> when (raw) {
                    "folder" -> "group"
                    "name" -> "issuer"
                    "login_username" -> "name"
                    "login_totp" -> "secret"
                    "type" -> "type"
                    else -> continue
                }

                vault && raw == "otpauth" -> "secret"

                vault && raw == "name" && has("username") -> "issuer"

                vault && fieldKey(raw) == "uri" -> continue

                else -> fieldKey(raw)
            }
            if (key.isEmpty()) continue
            if (columns.any { it.key == key }) invalidFile()
            columns.add(Column(column.index, key))
        }
        if (columns.any { it.key == "secret" || it.key == "uri" }) return Header(width, columns, bitwarden, vault)
        if (vault || width !in 2..positional.size) invalidFile()

        // Without an explicit OTP column, don't guess that a username/password pair is a token.
        val offset = if (width == 2) 1 else 0
        val key = first[2 - offset].trim()
        if (!key.startsWith("otpauth://", ignoreCase = true) &&
            (key.isEmpty() || fieldKey(key).isNotEmpty() || key.any { it !in 'A'..'Z' && it !in '2'..'7' && it != '=' && it != ' ' })
        ) {
            invalidFile()
        }
        val fields = mutableMapOf<String, String>()
        columns.clear()
        for (i in first.indices) {
            val name = positional[i + offset]
            columns.add(Column(i, name))
            fields[name] = first[i]
        }
        if (oversized) rows.reject(line) else rows.add(line, fields)
        return Header(width, columns)
    }

    private fun readRow(reader: Reader, header: Header, rows: FileRows) {
        val line = reader.line
        val fields = mutableMapOf<String, String>()
        var width = 0
        var next = 0
        var oversized = false
        do {
            val column = header.columns.getOrNull(next)
            if (column != null && column.index == width) {
                val value = reader.field(MAX_FIELD)
                if (value == null) oversized = true else fields[column.key] = value
                next++
            } else {
                reader.field(0)
            }
            width++
        } while (reader.more())
        if (width != header.width) return rows.reject(line, Reason.COLUMNS)
        if (oversized) return rows.reject(line)
        if (header.vault && fields["secret"].isNullOrBlank()) return rows.skip()
        if (header.bitwarden) {
            if (!isBitwardenLogin(fields.remove("type"))) return rows.reject(line, Reason.TYPE)
            fields["bitwarden"] = "true"
            if (fields["name"].isNullOrBlank()) fields.remove("name")
            if (fields["secret"].orEmpty().startsWith("otpauth://", ignoreCase = true)) {
                for (key in textFields) {
                    val value = fields[key] ?: continue
                    if (value.startsWith(GUARD) && value.length > GUARD.length && unsafe(value[GUARD.length])) {
                        fields[key] = value.substring(GUARD.length)
                    }
                }
            }
        }
        rows.add(line, fields)
    }

    // Android writes ,,1,issuer,,URI,issuer,period,digits without quoting either copy of issuer.
    private fun readAndroid(reader: Reader, rows: FileRows) {
        val line = reader.line
        val raw = reader.extendedAndroidRow()
        if (raw == null) {
            readRow(reader, shortAndroid, rows)
            return
        }
        // The Android exporter uses a percent-encoded URI but repeats the *raw* issuer.
        // Match the two copies exactly instead of guessing where a malformed column ends.
        val digitsAt = raw.lastIndexOf(',')
        val periodAt = raw.lastIndexOf(',', digitsAt - 1)
        val uriAt = raw.lastIndexOf(",,otpauth://", ignoreCase = true).takeIf { it >= 4 }
            ?: raw.lastIndexOf(",,steam://", ignoreCase = true)
        if (uriAt < 4 || periodAt <= uriAt + 2) return rows.reject(line, Reason.COLUMNS)
        val end = raw.indexOf(',', uriAt + 2)
        if (end < 0 || end >= periodAt) return rows.reject(line, Reason.COLUMNS)
        val issuer = raw.substring(4, uriAt)
        if (issuer != raw.substring(end + 1, periodAt)) return rows.reject(line, Reason.CONFLICT)
        val period = raw.substring(periodAt + 1, digitsAt)
        val digits = raw.substring(digitsAt + 1)
        if (period.toIntOrNull() == null || digits.toIntOrNull() == null) return rows.reject(line, Reason.COLUMNS)
        rows.add(
            line,
            mapOf(
                "bitwarden" to "true",
                "issuer" to issuer,
                "secret" to raw.substring(uriAt + 2, end),
                "period" to period,
                "digits" to digits,
            ),
        )
    }

    private class Reader(private val text: String) {
        private var position = 0
        var line = 1
            private set
        private val separator = separator()

        private fun separator(): Char {
            if (!hasRow()) invalidFile()
            if (text.startsWith("sep=", position, ignoreCase = true) && position + 5 <= text.length &&
                text[position + 4] in ",;\t" && (position + 5 == text.length || text[position + 5] in "\r\n")
            ) {
                val delimiter = text[position + 4]
                position += 5
                if (!hasRow()) invalidFile()
                return delimiter
            }
            var quoted = false
            for (i in position until text.length) {
                when (val c = text[i]) {
                    '"' -> quoted = !quoted
                    ',', ';', '\t' -> if (!quoted) return c
                    '\r', '\n' -> if (!quoted) break
                }
            }
            return ','
        }

        private fun newline() {
            if (text[position++] == '\r' && text.getOrNull(position) == '\n') position++
            line++
        }

        fun hasRow(): Boolean {
            while (position < text.length && text[position] in "\r\n") newline()
            return position < text.length
        }

        fun extendedAndroidRow(): String? {
            if (separator != ',' || !text.startsWith(",,1,", position)) return null
            val end = text.indexOfAny(charArrayOf('\r', '\n'), position).let { if (it == -1) text.length else it }
            if (end - position > MAX_FIELD + 2048) {
                position = end
                return ""
            }
            val raw = text.substring(position, end)
            if (raw.count { it == ',' } < 8) return null
            position = end
            return raw
        }

        fun more(): Boolean = when (text.getOrNull(position)) {
            separator -> {
                position++
                true
            }

            '\r', '\n', null -> false

            else -> invalidFile()
        }

        // Scan skipped fields with the same quoting rules, without copying passwords or notes.
        fun field(limit: Int): String? {
            val quoted = text.getOrNull(position) == '"'
            if (quoted) position++
            val start = position
            var escapes = 0
            while (position < text.length) {
                when (text[position]) {
                    separator -> if (!quoted) break

                    '\r', '\n' -> {
                        if (!quoted) break
                        newline()
                        continue
                    }

                    '"' -> {
                        if (!quoted) invalidFile()
                        if (text.getOrNull(position + 1) != '"') break
                        escapes++
                        position++
                    }
                }
                position++
            }
            val end = position
            if (quoted) {
                if (end == text.length) invalidFile()
                position++
            }
            val length = end - start - escapes
            if (limit == 0 || length > limit) return null
            if (escapes == 0) return text.substring(start, end)
            return buildString(length) {
                var i = start
                while (i < end) {
                    val c = text[i++]
                    append(c)
                    if (c == '"') i++
                }
            }
        }
    }
}
