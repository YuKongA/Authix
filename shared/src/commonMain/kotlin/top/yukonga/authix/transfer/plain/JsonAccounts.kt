package top.yukonga.authix.transfer.plain

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.descriptors.listSerialDescriptor
import kotlinx.serialization.descriptors.mapSerialDescriptor
import kotlinx.serialization.encoding.CompositeDecoder.Companion.DECODE_DONE
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.decodeStructure
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.otp.Base32

internal object JsonAccounts {
    // Only the optional envelope, array and flat record may open containers. This also
    // keeps the primitive decoder from building a tree for a malformed field.
    @OptIn(ExperimentalSerializationApi::class)
    private fun format(depth: Int) = Json {
        maxNestingDepth = depth
        exceptionsWithDebugInfo = false
        ignoreUnknownKeys = true
    }

    private val array = format(2)
    private val wrapped = format(3)

    fun write(accounts: List<Account>): String = accounts.joinToString(",", "[", "]") { account ->
        val otp = account.otp
        buildJsonObject {
            put("issuer", otp.issuer)
            put("name", otp.name)
            put("secret", Base32.encode(otp.secret))
            put("algorithm", otp.algorithm.name)
            put("digits", otp.digits)
            put("period", otp.period)
            put("group", account.group)
        }.toString()
    }

    fun read(text: String, emit: (Map<String, String>) -> Unit) {
        val rows = Rows(emit)
        try {
            when (text.firstOrNull { !it.isWhitespace() }) {
                '[' -> array.decodeFromString(rows, text)
                '{' -> wrapped.decodeFromString(Envelope(rows), text)
                else -> invalidFile()
            }
        } catch (_: SerializationException) {
            invalidFile()
        }
    }

    private class Envelope(private val rows: Rows) : DeserializationStrategy<Unit> {
        override val descriptor = buildClassSerialDescriptor("AccountFile") { element("accounts", rows.descriptor) }

        override fun deserialize(decoder: Decoder) = decoder.decodeStructure(descriptor) {
            if (decodeElementIndex(descriptor) != 0) invalidFile()
            decodeSerializableElement(descriptor, 0, rows)
            if (decodeElementIndex(descriptor) != DECODE_DONE) invalidFile()
        }
    }

    // Emit one row at a time so the account limit applies during parsing, not after it.
    private class Rows(private val emit: (Map<String, String>) -> Unit) : DeserializationStrategy<Unit> {
        override val descriptor = listSerialDescriptor(Row.descriptor)

        override fun deserialize(decoder: Decoder) = decoder.decodeStructure(descriptor) {
            while (true) {
                val index = decodeElementIndex(descriptor)
                if (index == DECODE_DONE) break
                emit(decodeSerializableElement(descriptor, index, Row))
            }
        }
    }

    private object Row : DeserializationStrategy<Map<String, String>> {
        private val scalar = JsonPrimitive.serializer()
        override val descriptor = mapSerialDescriptor(String.serializer().descriptor, scalar.descriptor)
        private val number = Regex("""-?(?:0|[1-9][0-9]*)(?:\.[0-9]+)?(?:[eE][+-]?[0-9]+)?""")

        // Map decoding exposes each key before a JsonObject could overwrite a duplicate.
        override fun deserialize(decoder: Decoder) = decoder.decodeStructure(descriptor) {
            val fields = mutableMapOf<String, String>()
            while (true) {
                val index = decodeElementIndex(descriptor)
                if (index == DECODE_DONE) break
                val key = fieldKey(decodeStringElement(descriptor, index))
                if (key in fields || decodeElementIndex(descriptor) != index + 1) invalidFile()
                val value = decodeSerializableElement(descriptor, index + 1, scalar)
                val content = content(key, value)
                if (key.isNotEmpty()) fields[key] = content
            }
            fields
        }

        private fun content(key: String, value: JsonPrimitive): String {
            if (value === JsonNull) return ""
            val text = value.content
            if (value.isString) {
                // Unpaired UTF-16 escapes would be replaced on the next UTF-8 export.
                var i = 0
                while (i < text.length) {
                    val c = text[i++]
                    if (c.isHighSurrogate()) {
                        if (i == text.length || !text[i++].isLowSurrogate()) invalidFile()
                    } else if (c.isLowSurrogate()) invalidFile()
                }
            } else {
                // JsonPrimitive preserves unquoted tokens verbatim, including malformed literals.
                when (key) {
                    "digits", "period", "counter" -> if (!number.matches(text)) invalidFile()
                    "" -> if (text != "true" && text != "false" && !number.matches(text)) invalidFile()
                    else -> invalidFile()
                }
            }
            return text
        }
    }
}
