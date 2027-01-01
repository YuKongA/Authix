package top.yukonga.authix.transfer.plain

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import top.yukonga.authix.accounts.AccountCodec

internal object JsonDocument {
    // A 1PUX item can include dozens of nested fields. Also bound the number of nodes:
    // a small input made of empty containers can otherwise allocate a very large tree.
    private const val MAX_NODES = AccountCodec.MAX_COUNT * 128

    @OptIn(ExperimentalSerializationApi::class)
    private val json = Json {
        maxNestingDepth = 24
        exceptionsWithDebugInfo = false
    }
    private val number = Regex("""-?(?:0|[1-9][0-9]*)(?:\.[0-9]+)?(?:[eE][+-]?[0-9]+)?""")

    fun parse(text: String): JsonElement {
        val members = countMembers(text)
        val root = try {
            json.parseToJsonElement(text)
        } catch (_: SerializationException) {
            invalidFile()
        }
        // JsonObject keeps only the last occurrence of a key. Each unquoted colon must
        // still have a corresponding member, including escaped and nested duplicates.
        if (validate(root) != members) invalidFile()
        return root
    }

    private fun countMembers(text: String): Int {
        var nodes = 0
        var members = 0
        var i = 0
        while (i < text.length) {
            when (text[i++]) {
                '"' -> while (i < text.length) {
                    when (val c = text[i++]) {
                        '\\' -> i++
                        '"' -> break
                        else -> if (c < ' ') invalidFile()
                    }
                }

                ':' -> members++

                '{', '[', ',' -> if (++nodes > MAX_NODES) invalidFile()
            }
        }
        return members
    }

    private fun validate(value: JsonElement): Int = when (value) {
        is JsonObject -> value.size + value.values.sumOf(::validate)

        is JsonArray -> value.sumOf(::validate)

        is JsonPrimitive -> {
            // JsonPrimitive preserves arbitrary unquoted literals, even in strict mode.
            if (!value.isString && value !== JsonNull && value.content != "true" && value.content != "false" &&
                !number.matches(value.content)
            ) {
                invalidFile()
            }
            0
        }
    }
}
