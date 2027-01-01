package top.yukonga.authix.transfer.plain

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.plain.FileIssue.Reason
import kotlin.uuid.Uuid

internal object JsonAccounts {
    fun write(accounts: List<Account>): String {
        val folders = mutableMapOf<String, String>()
        for (account in accounts) {
            val group = account.group
            if (group.isNotEmpty() && group !in folders) folders[group] = Uuid.random().toString()
        }
        return buildJsonObject {
            put("encrypted", false)
            putJsonArray("folders") {
                for ((name, id) in folders) {
                    addJsonObject {
                        put("id", id)
                        put("name", name)
                    }
                }
            }
            putJsonArray("items") {
                for (account in accounts) {
                    addJsonObject {
                        put("id", Uuid.random().toString())
                        put("folderId", folders[account.group])
                        put("organizationId", JsonNull)
                        put("collectionIds", JsonNull)
                        put("notes", JsonNull)
                        put("type", 1)
                        put("name", exportTitle(account))
                        put("favorite", false)
                        putJsonObject("login") {
                            put("username", account.otp.name)
                            put("totp", portableUri(account))
                        }
                    }
                }
            }
        }.toString()
    }

    fun read(text: String, rows: FileRows) {
        val root = JsonDocument.parse(text)
        try {
            JsonImport(rows).read(root)
        } catch (_: InvalidField) {
            // A malformed field outside a record belongs to the file structure.
            invalidFile()
        }
    }
}

private val containers = setOf(
    "accounts", "items", "entries", "services", "authenticators", "Authenticators", "tokens", "codes", "data", "db",
)

private class JsonImport(private val rows: FileRows) {
    private var index = 0

    fun read(root: JsonElement) {
        if (root is JsonArray) return records(root) { generic(it) }
        if (root is JsonPrimitive) {
            if (!root.isString || !root.content.startsWith("otpauth://", ignoreCase = true)) invalidFile()
            return records(listOf(root)) { generic(it) }
        }
        if (root !is JsonObject) invalidFile()
        checkEncryption(root)
        var container: String? = null
        for (key in root.keys) {
            if (key in containers) {
                if (container != null) invalidFile()
                container = key
            }
        }
        if (container == null) {
            if (root.keys.none { it == "login" || it == "info" || fieldKey(it).isNotEmpty() }) invalidFile()
            return records(listOf(root)) { generic(it) }
        }
        val source = root[container]
        if (container == "db") {
            val db = source as? JsonObject ?: invalidFile()
            val groups = names(db["groups"], "uuid")
            return records(db["entries"] as? JsonArray ?: invalidFile()) { generic(it, groups) }
        }
        val items = source as? JsonArray ?: invalidFile()
        when {
            container == "accounts" && items.any { it is JsonObject && "vaults" in it } -> onePassword(items)

            container == "items" && (
                "encrypted" in root || "folders" in root || "collections" in root ||
                    items.any { it is JsonObject && "login" in it }
                ) -> {
                val folders = names(root["folders"])
                val collections = names(root["collections"])
                records(items) { bitwarden(it.record(), folders, collections) }
            }

            container == "Authenticators" -> stratum(root, items)

            container == "services" -> {
                val groups = names(root["groups"])
                records(items) {
                    if (it is JsonObject && it["otp"] is JsonObject) twoFas(it, groups) else generic(it, groups)
                }
            }

            else -> {
                val groups = if (container == "accounts") names(root["folders"]) else names(root["groups"], "uuid")
                records(items) { generic(it, groups) }
            }
        }
    }

    private fun checkEncryption(root: JsonObject) {
        val header = root["header"] as? JsonObject
        if (root["encrypted"].flag() || root["passwordProtected"].flag() ||
            (root["db"] as? JsonPrimitive)?.isString == true ||
            header?.get("slots").present() || header?.get("params").present() ||
            !root["servicesEncrypted"].text().isNullOrBlank() ||
            ("services" in root && !root["reference"].text().isNullOrBlank()) ||
            ("kdfParams" in root && "encryptedData" in root)
        ) {
            throw TransferFailure(TransferFailure.Reason.ACCOUNT_FILE_ENCRYPTED)
        }
    }

    private inline fun records(items: List<JsonElement>, consume: (JsonElement) -> Unit) {
        for (item in items) {
            index++
            try {
                consume(item)
            } catch (failure: InvalidField) {
                rows.reject(index, failure.reason)
            }
        }
    }

    // Only read the provider's TOTP field. Never infer it from passwords, custom fields,
    // login URLs, notes, or the vault's own encryption key.
    private fun bitwarden(item: JsonObject, folders: Map<String, String>, collections: Map<String, String>) {
        val login = item["login"].optionalObject()
        val secret = login?.get("totp").text()
        if (secret.isNullOrBlank()) return rows.skip()
        if (!isBitwardenLogin(item["type"].text(number = true))) return rows.reject(index, Reason.TYPE)
        val group = folders[item["folderId"].text()] ?: item["collectionIds"].valuesOrEmpty().firstNotNullOfOrNull {
            collections[it.text()]
        }
        add(item["name"].text(), login?.get("username").text(), secret, group) { put("bitwarden", "true") }
    }

    private fun onePassword(accounts: JsonArray) {
        for (account in accounts) {
            val vaults = account.record()["vaults"] as? JsonArray ?: invalidFile()
            for (vault in vaults) {
                val data = vault.record()
                val group = data["attrs"].optionalObject()?.get("name").text()
                records(data["items"] as? JsonArray ?: invalidFile()) { onePasswordItem(it.record(), group) }
            }
        }
    }

    private fun onePasswordItem(item: JsonObject, group: String?) {
        val details = item["details"].optionalObject()
        var username: String? = null
        for (field in details?.get("loginFields").valuesOrEmpty()) {
            val login = field.record()
            if (login["designation"].text() != "username") continue
            if (username != null) throw InvalidField(Reason.CONFLICT)
            username = login["value"].text()
        }
        val title = item["overview"].optionalObject()?.get("title").text()
        var found = false
        for (section in details?.get("sections").valuesOrEmpty()) {
            for (field in section.record()["fields"].valuesOrEmpty()) {
                val value = field.record()["value"] as? JsonObject ?: continue
                val secret = value["totp"].text()
                if (secret.isNullOrBlank()) continue
                add(title, username, secret, group)
                found = true
            }
        }
        if (!found) rows.skip()
    }

    private fun twoFas(service: JsonObject, groups: Map<String, String>) {
        val otp = service["otp"].record()
        val issuer = otp["issuer"].text()?.takeIf { it.isNotBlank() } ?: service["name"].text()
        val name = otp["account"].text()?.takeIf { it.isNotBlank() } ?: otp["label"].text()
        val secret = service["secret"].text()?.takeIf { it.isNotBlank() }
            ?: otp["link"].text()?.takeIf { it.startsWith("otpauth://", ignoreCase = true) }
        add(issuer, name, secret, groups[service["groupId"].text()]) {
            put("algorithm", otp["algorithm"].text().orEmpty())
            put("digits", otp["digits"].text(number = true).orEmpty())
            put("period", otp["period"].text(number = true).orEmpty())
            put("type", otp["tokenType"].text().orEmpty())
            put("counter", otp["counter"].text(number = true).counter())
        }
    }

    private fun stratum(root: JsonObject, items: JsonArray) {
        val categories = names(root["Categories"], "Id", "Name")
        val membership = mutableMapOf<String, String>()
        for (value in root["AuthenticatorCategories"].valuesOrEmpty()) {
            val link = value.record()
            val group = categories[link["CategoryId"].text()] ?: continue
            val secret = link["AuthenticatorSecret"].text() ?: continue
            if (secret !in membership) membership[secret] = group
        }
        records(items) { entry ->
            val item = entry.record()
            // Both Authenticator Pro and Stratum serialize Totp = 2 and a Base32 Secret.
            val type = item["Type"].text(number = true)
            if (type != "2" && !type.equals("totp", ignoreCase = true)) return@records rows.reject(index, Reason.TYPE)
            val secret = item["Secret"].text()
            add(item["Issuer"].text(), item["Username"].text(), secret, membership[secret]) {
                val algorithm = when (val value = item["Algorithm"].text(number = true)) {
                    "0" -> "SHA1"
                    "1" -> "SHA256"
                    "2" -> "SHA512"
                    else -> value.orEmpty()
                }
                put("algorithm", algorithm)
                put("digits", item["Digits"].text(number = true).orEmpty())
                put("period", item["Period"].text(number = true).orEmpty())
                put("counter", item["Counter"].text(number = true).counter())
                for ((key, value) in item) {
                    if (fieldKey(key) == "encoding") {
                        if (put("encoding", value.text().orEmpty()) != null) throw InvalidField(Reason.CONFLICT)
                    }
                }
            }
        }
    }

    private fun generic(value: JsonElement, groups: Map<String, String> = emptyMap()) {
        if (value is JsonPrimitive && value.isString) {
            rows.add(index, mapOf("uri" to value.text().orEmpty()))
            return
        }
        val item = value.record()
        if ("login" in item) return bitwarden(item, groups, emptyMap())
        val fields = mutableMapOf<String, String>()
        fun collect(source: JsonObject) {
            for ((key, raw) in source) {
                if ((key == "otp" || key == "totp") && raw is JsonObject) {
                    collect(raw)
                    continue
                }
                val field = when (key) {
                    "kind" -> "type" // Raivo
                    "timer" -> "period"
                    "issuerName" -> "issuer" // LastPass Authenticator
                    else -> fieldKey(key)
                }
                if (field.isEmpty()) continue
                if (field in fields) throw InvalidField(Reason.CONFLICT)
                val numeric = field == "digits" || field == "period" || field == "counter"
                fields[field] = raw.text(number = numeric).orEmpty()
            }
        }
        collect(item)
        item["info"].optionalObject()?.let(::collect)
        if (fields.isEmpty()) return rows.reject(index)
        if ("kind" in item) fields["counter"] = fields["counter"].counter()
        val group = when {
            "folderData" in item -> groups[item["folderData"].optionalObject()?.get("folderId").text(number = true)]
            "groupId" in item -> groups[item["groupId"].text()]
            else -> item["groups"].valuesOrEmpty().firstNotNullOfOrNull { groups[it.text()] }
        }
        if (group != null && fields["group"].isNullOrBlank()) fields["group"] = group
        rows.add(index, fields)
    }

    private inline fun add(
        issuer: String?,
        name: String?,
        secret: String?,
        group: String?,
        options: MutableMap<String, String>.() -> Unit = {},
    ) {
        val fields = mutableMapOf<String, String>()
        if (issuer != null) fields["issuer"] = issuer
        if (name != null) fields["name"] = name
        if (secret != null) fields["secret"] = secret
        if (group != null) fields["group"] = group
        fields.options()
        rows.add(index, fields)
    }
}

private fun names(source: JsonElement?, id: String = "id", name: String = "name"): Map<String, String> {
    if (!source.present()) return emptyMap()
    val names = mutableMapOf<String, String>()
    for (value in source.valuesOrEmpty()) {
        val entry = value.record()
        val key = entry[id].text(number = true) ?: continue
        val label = entry[name].text() ?: continue
        if (names.put(key, label) != null) invalidFile()
    }
    return names
}

private class InvalidField(val reason: Reason = Reason.INVALID) : Exception()

private fun JsonElement?.present() = this != null && this !== JsonNull
private fun JsonElement?.record() = this as? JsonObject ?: throw InvalidField()
private fun JsonElement?.optionalObject() = if (present()) record() else null
private fun JsonElement?.valuesOrEmpty(): List<JsonElement> = when (this) {
    null, JsonNull -> emptyList()
    is JsonArray -> this
    else -> throw InvalidField()
}

private fun JsonElement?.text(number: Boolean = false): String? {
    if (!present()) return null
    if (this !is JsonPrimitive) throw InvalidField()
    if (!isString) {
        if (!number || content == "true" || content == "false") throw InvalidField()
        return content
    }
    // Unpaired escapes would be replaced on the next UTF-8 export.
    val text = content
    var i = 0
    while (i < text.length) {
        val c = text[i++]
        if (c.isHighSurrogate()) {
            if (i == text.length || !text[i++].isLowSurrogate()) throw InvalidField()
        } else if (c.isLowSurrogate()) {
            throw InvalidField()
        }
    }
    return text
}

private fun JsonElement?.flag(): Boolean = when {
    !present() -> false
    this !is JsonPrimitive -> invalidFile()
    content.equals("true", ignoreCase = true) -> true
    content.equals("false", ignoreCase = true) -> false
    else -> invalidFile()
}

// Some exporters include an unused zero counter on time-based tokens.
private fun String?.counter() = if (this == "0") "" else orEmpty()
