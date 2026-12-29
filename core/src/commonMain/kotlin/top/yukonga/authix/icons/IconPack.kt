package top.yukonga.authix.icons

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import top.yukonga.authix.otp.Otp
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason

data class IconPackMetadata(
    val uuid: String,
    val name: String,
    val version: Int,
    val iconCount: Int,
)

data class IconEntry(
    val filename: String,
    val name: String?,
    val category: String?,
    val issuers: List<String>,
)

class IconAsset(
    val filename: String,
    val bytes: ByteArray,
    val isSvg: Boolean,
) {
    val contentHash: Int by lazy { bytes.contentHashCode() }
}

data class MatchedIcon(
    val pack: IconPack,
    val asset: IconAsset,
)

fun List<IconPack>.findIcon(otp: Otp): MatchedIcon? = findIcon(otp.issuer, otp.name)

fun List<IconPack>.findIcon(issuer: String, accountName: String = ""): MatchedIcon? {
    for (pack in this) {
        val asset = pack.find(issuer, accountName)
        if (asset != null) return MatchedIcon(pack, asset)
    }
    return null
}

class IconPack internal constructor(
    val metadata: IconPackMetadata,
    val entries: List<IconEntry>,
    private val assets: Map<String, IconAsset>,
) {
    private val exactIssuers: Map<String, IconAsset>
    private val compactIssuers: Map<String, IconAsset>
    private val fallbackNames: Map<String, IconAsset>

    init {
        val exact = LinkedHashMap<String, IconAsset>()
        val compact = LinkedHashMap<String, IconAsset>()
        val names = LinkedHashMap<String, IconAsset>()
        for (entry in entries) {
            val asset = assets[entry.filename] ?: continue
            for (issuer in entry.issuers) {
                val lower = issuer.trim().lowercase()
                if (lower.isNotEmpty()) {
                    exact.putIfAbsent(lower, asset)
                    val stripped = stripQualifiers(lower)
                    if (stripped.isNotEmpty()) exact.putIfAbsent(stripped, asset)
                    val comp = compactKey(stripped.ifEmpty { lower })
                    if (comp.isNotEmpty()) compact.putIfAbsent(comp, asset)
                }
            }
            val displayName = entry.name?.trim()?.lowercase()
            if (!displayName.isNullOrEmpty()) {
                names.putIfAbsent(displayName, asset)
                val comp = compactKey(displayName)
                if (comp.isNotEmpty()) names.putIfAbsent(comp, asset)
            }
            val stem = filenameStem(entry.filename).lowercase()
            if (stem.isNotEmpty()) {
                names.putIfAbsent(stem, asset)
                val comp = compactKey(stem)
                if (comp.isNotEmpty()) names.putIfAbsent(comp, asset)
            }
        }
        exactIssuers = exact
        compactIssuers = compact
        fallbackNames = names
    }

    fun find(otp: Otp): IconAsset? = find(otp.issuer, otp.name)

    fun find(issuer: String, accountName: String = ""): IconAsset? {
        val primary = issuer.trim()
        if (primary.isNotEmpty()) {
            matchCandidate(primary)?.let { return it }
        }
        val fallback = extractFallbackIssuer(accountName)
        if (fallback.isNotEmpty()) {
            matchCandidate(fallback)?.let { return it }
        }
        return null
    }

    private fun matchCandidate(raw: String): IconAsset? {
        val lower = raw.trim().lowercase()
        if (lower.isEmpty()) return null

        val variants = buildList {
            add(lower)
            val withoutParens = lower.substringBefore('(').trim()
            if (withoutParens.isNotEmpty() && withoutParens != lower) add(withoutParens)
            val stripped = stripQualifiers(lower)
            if (stripped.isNotEmpty() && stripped !in this) add(stripped)
            val domainRoot = extractDomainLabel(withoutParens)
            if (domainRoot.isNotEmpty() && domainRoot !in this) add(domainRoot)
        }

        for (candidate in variants) {
            exactIssuers[candidate]?.let { return it }
        }
        for (candidate in variants) {
            val comp = compactKey(candidate)
            if (comp.isNotEmpty()) compactIssuers[comp]?.let { return it }
        }
        for (candidate in variants) {
            fallbackNames[candidate]?.let { return it }
            val comp = compactKey(candidate)
            if (comp.isNotEmpty()) fallbackNames[comp]?.let { return it }
        }
        return null
    }
}

object IconPackParser {
    const val MAX_PACK_BYTES = 32 * 1024 * 1024
    const val MAX_UNCOMPRESSED_BYTES = 64L * 1024 * 1024
    const val MAX_ICON_BYTES = 2 * 1024 * 1024
    const val MAX_ENTRIES = 10_000

    private val json = Json {
        isLenient = true
    }

    private val supportedExtensions = setOf("svg", "png", "webp", "jpg", "jpeg")

    private fun JsonObject.stringOrNull(key: String): String? {
        val value = this[key] as? JsonPrimitive ?: return null
        return if (value.isString) value.content else null
    }

    private fun JsonObject.intOrDefault(key: String, default: Int): Int {
        val value = this[key] as? JsonPrimitive ?: return default
        return value.intOrNull ?: default
    }

    fun parse(rawEntries: Map<String, ByteArray>): IconPack {
        val normalized = LinkedHashMap<String, ByteArray>(rawEntries.size)
        for ((rawPath, bytes) in rawEntries) {
            val path = sanitizeZipPath(rawPath) ?: continue
            normalized[path] = bytes
        }

        val (prefix, manifestBytes) = locateManifest(normalized)
            ?: throw TransferFailure(Reason.ICON_PACK_INVALID)

        val manifestText = try {
            manifestBytes.decodeToString(throwOnInvalidSequence = true)
        } catch (_: Exception) {
            throw TransferFailure(Reason.ICON_PACK_INVALID)
        }

        val root = try {
            json.parseToJsonElement(manifestText) as? JsonObject
        } catch (_: Exception) {
            null
        } ?: throw TransferFailure(Reason.ICON_PACK_INVALID)

        val packName = root.stringOrNull("name")?.trim().orEmpty()
        val rawIcons = root["icons"] as? JsonArray
        if (packName.isEmpty() || rawIcons == null || rawIcons.isEmpty()) {
            throw TransferFailure(Reason.ICON_PACK_INVALID)
        }

        val entries = ArrayList<IconEntry>(rawIcons.size)
        val assets = LinkedHashMap<String, IconAsset>(rawIcons.size)
        val lowerIndex = normalized.entries.associateBy({ it.key.lowercase() }, { it.key })

        for (element in rawIcons) {
            val icon = element as? JsonObject ?: continue
            val rawFilename = icon.stringOrNull("filename") ?: continue
            val relPath = sanitizeZipPath(rawFilename) ?: continue
            val ext = relPath.substringAfterLast('.', "").lowercase()
            if (ext !in supportedExtensions) continue
            val fullPath = if (prefix.isEmpty()) relPath else "$prefix$relPath"
            val resolvedKey = when {
                fullPath in normalized -> fullPath
                else -> lowerIndex[fullPath.lowercase()]
            } ?: continue
            val bytes = normalized[resolvedKey] ?: continue
            if (bytes.isEmpty() || bytes.size > MAX_ICON_BYTES) continue
            val rawIssuers = (icon["issuer"] as? JsonArray)?.mapNotNull { item ->
                val primitive = item as? JsonPrimitive
                if (primitive != null && primitive.isString) primitive.content.trim().takeIf(String::isNotEmpty) else null
            }.orEmpty()
            assets.putIfAbsent(relPath, IconAsset(relPath, bytes, isSvg = ext == "svg"))
            entries.add(
                IconEntry(
                    filename = relPath,
                    name = icon.stringOrNull("name")?.trim()?.takeIf { it.isNotEmpty() },
                    category = icon.stringOrNull("category")?.trim()?.takeIf { it.isNotEmpty() },
                    issuers = rawIssuers,
                ),
            )
        }

        if (entries.isEmpty()) {
            throw TransferFailure(Reason.ICON_PACK_INVALID)
        }

        val metadata = IconPackMetadata(
            uuid = root.stringOrNull("uuid")?.trim().orEmpty().ifEmpty { packName.lowercase() },
            name = packName,
            version = root.intOrDefault("version", 1).coerceAtLeast(1),
            iconCount = assets.size,
        )
        return IconPack(metadata, entries, assets)
    }

    private fun locateManifest(entries: Map<String, ByteArray>): Pair<String, ByteArray>? {
        entries["pack.json"]?.let { return "" to it }
        val candidates = entries.keys.filter { it.endsWith("/pack.json", ignoreCase = true) || it.equals("pack.json", ignoreCase = true) }
        val match = candidates.minByOrNull { it.count { ch -> ch == '/' } } ?: return null
        val prefix = match.substringBeforeLast('/', "")
        val normalizedPrefix = if (prefix.isEmpty()) "" else "$prefix/"
        return normalizedPrefix to (entries[match] ?: return null)
    }

    fun sanitizeZipPath(raw: String): String? {
        val unified = raw.replace('\\', '/').trimStart('/')
        if (unified.isEmpty() || unified.endsWith('/')) return null
        val parts = unified.split('/')
        if (parts.any { it.isEmpty() || it == "." || it == ".." }) return null
        return parts.joinToString("/")
    }
}

private fun stripQualifiers(value: String): String {
    val noParens = value.substringBefore('(').trim()
    val noScheme = noParens.removePrefix("https://").removePrefix("http://").substringBefore('/')
    return noScheme.removePrefix("www.").trim()
}

private fun extractDomainLabel(value: String): String {
    val cleaned = value.removePrefix("https://").removePrefix("http://").substringBefore('/').trim()
    if ('.' !in cleaned || ' ' in cleaned) return ""
    val labels = cleaned.split('.').filter { it.isNotEmpty() }
    if (labels.size < 2) return ""
    val genericSubdomains = setOf("www", "accounts", "account", "auth", "login", "id", "sso", "my", "app", "portal", "console", "cloud", "mail", "m")
    val secondLevelTlds = setOf("co", "com", "org", "net", "gov", "edu", "ac")
    val coreIndex = if (labels.size >= 3 && labels[labels.lastIndex - 1] in secondLevelTlds && labels.last().length == 2) {
        labels.lastIndex - 2
    } else {
        labels.lastIndex - 1
    }
    val candidate = labels.getOrNull(coreIndex) ?: return ""
    return if (candidate in genericSubdomains) "" else candidate
}

private fun compactKey(value: String): String = buildString(value.length) {
    for (ch in value) {
        if (ch.isLetterOrDigit()) append(ch.lowercaseChar())
    }
}

private fun filenameStem(path: String): String {
    val file = path.substringAfterLast('/')
    return file.substringBeforeLast('.', file)
}

private fun extractFallbackIssuer(accountName: String): String {
    val trimmed = accountName.trim()
    if (trimmed.isEmpty()) return ""
    val beforeColon = trimmed.substringBefore(':').trim()
    if (':' in trimmed && beforeColon.isNotEmpty()) return beforeColon
    return trimmed
}

private fun <K, V> MutableMap<K, V>.putIfAbsent(key: K, value: V) {
    if (key !in this) put(key, value)
}
