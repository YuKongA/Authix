package top.yukonga.authix.transfer.plain

import top.yukonga.authix.accounts.Account
import top.yukonga.authix.otp.Base32

internal object CsvAccounts {
    // Only our marked exports use a leading apostrophe to protect spreadsheet cells.
    private const val ESCAPE_COLUMN = "authix_escaped"
    private val textFields = listOf("issuer", "name", "group")

    fun write(accounts: List<Account>): String = buildString {
        fun textCell(value: String) {
            append('"')
            val first = value.firstOrNull()
            if (first != null && (first.isWhitespace() || first in "'=+-@＝＋－＠\uFEFF")) append('\'')
            for (c in value) {
                if (c == '"') append('"')
                append(c)
            }
            append('"')
        }

        append("issuer,name,secret,algorithm,digits,period,group,$ESCAPE_COLUMN\r\n")
        for (account in accounts) {
            val otp = account.otp
            textCell(otp.issuer)
            append(',')
            textCell(otp.name)
            append(',').append(Base32.encode(otp.secret))
            append(',').append(otp.algorithm.name)
            append(',').append(otp.digits)
            append(',').append(otp.period).append(',')
            textCell(account.group)
            append(",1\r\n")
        }
    }

    fun read(text: String, emit: (Map<String, String>) -> Unit) {
        val reader = Reader(text)
        if (!reader.hasRow()) invalidFile()
        // Retain positions only for recognized columns, even for very wide input.
        val columns = mutableListOf<Column>()
        var width = 0
        do {
            val raw = reader.field()
            val key = if (raw == ESCAPE_COLUMN) raw else fieldKey(raw)
            if (key.isNotEmpty()) {
                if (columns.any { it.key == key }) invalidFile()
                columns.add(Column(width, key))
            }
            width++
        } while (reader.comma())
        if (columns.none { it.key == "name" } || columns.none { it.key == "secret" }) invalidFile()

        while (reader.hasRow()) {
            val row = mutableMapOf<String, String>()
            var next = 0
            for (index in 0 until width) {
                val column = columns.getOrNull(next)
                if (column != null && column.index == index) {
                    row[column.key] = reader.field()
                    next++
                } else {
                    reader.field(keep = false)
                }
                if (reader.comma() != (index < width - 1)) invalidFile()
            }
            when (row.remove(ESCAPE_COLUMN)) {
                null -> Unit
                "1" -> for (key in textFields) {
                    val value = row[key] ?: continue
                    if (value.startsWith('\'')) row[key] = value.substring(1)
                }
                else -> invalidFile()
            }
            emit(row)
        }
    }

    private class Column(val index: Int, val key: String)

    private class Reader(private val text: String) {
        private var position = 0

        fun hasRow(): Boolean {
            while (position < text.length && (text[position] == '\r' || text[position] == '\n')) position++
            return position < text.length
        }

        fun comma(): Boolean = when (text.getOrNull(position)) {
            ',' -> {
                position++
                true
            }
            '\r', '\n', null -> false
            else -> invalidFile()
        }

        fun field(keep: Boolean = true): String {
            if (text.getOrNull(position) == '"') return quotedField(keep)
            val start = position
            while (position < text.length) {
                when (text[position]) {
                    ',', '\r', '\n' -> break
                    '"' -> invalidFile()
                }
                position++
            }
            return if (keep) text.substring(start, position) else ""
        }

        private fun quotedField(keep: Boolean): String {
            val start = ++position
            var escapes = 0
            while (true) {
                val end = text.indexOf('"', position)
                if (end < 0) invalidFile()
                position = end + 1
                if (text.getOrNull(position) != '"') {
                    if (!keep) return ""
                    if (escapes == 0) return text.substring(start, end)
                    return buildString(end - start - escapes) {
                        var i = start
                        while (i < end) {
                            val c = text[i++]
                            append(c)
                            if (c == '"') i++
                        }
                    }
                }
                escapes++
                position++
            }
        }
    }
}
