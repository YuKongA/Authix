package top.yukonga.authix.vault

import top.yukonga.authix.crypto.Crypto
import top.yukonga.authix.vault.VaultException.Reason.INVALID

/**
 * Type/version | vault ID | protection | sealed body size (u32 BE) | wrappers | header seal | sealed body.
 * The password wrapper includes its salt. No dummy password or key is stored for key-only vaults.
 */
internal class VaultEnvelope private constructor(
    val bytes: ByteArray,
    private val prefix: ByteArray,
    val protection: Protection,
    private val master: ByteArray?,
    private val platform: ByteArray?,
) {
    private val headerSize = WRAPPERS_OFFSET + (master?.size ?: 0) + (platform?.size ?: 0)
    private val bodyOffset = headerSize + Crypto.OVERHEAD

    suspend fun unwrap(access: VaultAccess): ByteArray = when (access) {
        is VaultAccess.Password -> {
            val wrapper = master ?: throw VaultException(INVALID)
            guarded(INVALID) {
                val salt = wrapper.copyOfRange(0, SALT_SIZE)
                Crypto.derive(access.value, salt).useKey { key ->
                    Crypto.open(key, wrapper.copyOfRange(SALT_SIZE, wrapper.size), prefix + PASSWORD + salt)
                }
            }
        }
        is VaultAccess.Device -> {
            if (!protection.hasDevice) throw VaultException(INVALID)
            access.key.unwrap(checkNotNull(platform).copyOf(), prefix + DEVICE)
        }
        is VaultAccess.Automatic -> {
            if (protection != Protection.AUTOMATIC) throw VaultException(INVALID)
            access.key.unwrap(checkNotNull(platform).copyOf(), prefix + AUTOMATIC)
        }
    }

    private fun headerAad(): ByteArray = ByteArray(1 + headerSize + TAG_SIZE).also { aad ->
        aad[0] = HEADER
        bytes.copyInto(aad, 1, 0, headerSize)
        bytes.copyInto(aad, 1 + headerSize, bytes.size - TAG_SIZE)
    }

    suspend fun authenticate(key: ByteArray) {
        if (key.size != KEY_SIZE) throw VaultException(INVALID)
        guarded(INVALID) { Crypto.open(key, bytes.copyOfRange(headerSize, bodyOffset), headerAad()) }
    }

    suspend fun decrypt(key: ByteArray): ByteArray = guarded(INVALID) {
        Crypto.open(key, bytes.copyOfRange(bodyOffset, bytes.size), prefix + BODY)
    }

    suspend fun changePassword(key: ByteArray, password: String): VaultEnvelope {
        if (protection == Protection.AUTOMATIC) throw VaultException(INVALID)
        val next = if (platform == null) Protection.PASSWORD else Protection.COMBINED
        return encode(key, prefix, next, wrapPassword(key, prefix, password), platform, bytes, bodyOffset)
    }

    suspend fun changeDevice(key: ByteArray, newDevice: DeviceKey?): VaultEnvelope {
        if (master == null) throw VaultException(INVALID)
        val wrapped = newDevice?.let { wrapPlatform(key, it, prefix + DEVICE) }
        val next = if (wrapped == null) Protection.PASSWORD else Protection.COMBINED
        return encode(key, prefix, next, master, wrapped, bytes, bodyOffset)
    }

    suspend fun changePayload(key: ByteArray, payload: ByteArray): VaultEnvelope =
        encode(key, prefix, protection, master, platform, sealPayload(key, prefix, payload))

    companion object {
        private val format = "AUTHIXV\u0001".encodeToByteArray()
        private const val PASSWORD: Byte = 1
        private const val DEVICE: Byte = 2
        private const val BODY: Byte = 3
        private const val HEADER: Byte = 4
        private const val AUTOMATIC: Byte = 5
        private const val ID_SIZE = 16
        private const val SALT_SIZE = 16
        private const val TAG_SIZE = 16
        const val KEY_SIZE = 32
        private const val WRAP_SIZE = KEY_SIZE + Crypto.OVERHEAD
        private const val FLAG_OFFSET = 8 + ID_SIZE
        private const val LENGTH_OFFSET = FLAG_OFFSET + 1
        private const val WRAPPERS_OFFSET = LENGTH_OFFSET + Int.SIZE_BYTES
        private const val MIN_SIZE = WRAPPERS_OFFSET + WRAP_SIZE + 2 * Crypto.OVERHEAD
        const val MAX_PAYLOAD = 8 * 1024 * 1024
        const val MAX_SIZE = MIN_SIZE + SALT_SIZE + WRAP_SIZE + MAX_PAYLOAD

        fun parse(bytes: ByteArray): VaultEnvelope {
            if (bytes.size !in MIN_SIZE..MAX_SIZE || format.indices.any { bytes[it] != format[it] }) {
                throw VaultException(INVALID)
            }
            val mode = Protection.entries.firstOrNull { it.flag == bytes[FLAG_OFFSET] } ?: throw VaultException(INVALID)
            val masterSize = if (mode.hasPassword) SALT_SIZE + WRAP_SIZE else 0
            val platformSize = if (mode == Protection.PASSWORD) 0 else WRAP_SIZE
            val platformOffset = WRAPPERS_OFFSET + masterSize
            val payloadSize = bytes.size - platformOffset - platformSize - 2 * Crypto.OVERHEAD
            if (payloadSize !in 0..MAX_PAYLOAD) throw VaultException(INVALID)
            val size = payloadSize + Crypto.OVERHEAD
            for (i in 0 until Int.SIZE_BYTES) {
                if (bytes[LENGTH_OFFSET + i] != (size ushr (24 - 8 * i)).toByte()) throw VaultException(INVALID)
            }
            return VaultEnvelope(
                bytes, bytes.copyOfRange(0, FLAG_OFFSET), mode,
                if (masterSize > 0) bytes.copyOfRange(WRAPPERS_OFFSET, platformOffset) else null,
                if (platformSize > 0) bytes.copyOfRange(platformOffset, platformOffset + platformSize) else null,
            )
        }

        suspend fun create(key: ByteArray, access: VaultAccess, payload: ByteArray): VaultEnvelope {
            if (payload.size > MAX_PAYLOAD) throw VaultException(INVALID)
            val prefix = format + guarded(INVALID) { Crypto.random(ID_SIZE) }
            val master = if (access is VaultAccess.Password) wrapPassword(key, prefix, access.value) else null
            val platform = when (access) {
                is VaultAccess.Password -> null
                is VaultAccess.Device -> wrapPlatform(key, access.key, prefix + DEVICE)
                is VaultAccess.Automatic -> wrapPlatform(key, access.key, prefix + AUTOMATIC)
            }
            return encode(key, prefix, access.protection, master, platform, sealPayload(key, prefix, payload))
        }

        private suspend fun wrapPlatform(key: ByteArray, device: DeviceKey, aad: ByteArray): ByteArray {
            val wrapped = key.copyOf().useKey { device.wrap(it, aad) }
            if (wrapped.size != WRAP_SIZE) throw VaultException(INVALID)
            return wrapped
        }

        private suspend fun wrapPassword(key: ByteArray, prefix: ByteArray, password: String): ByteArray =
            guarded(INVALID) {
                val salt = Crypto.random(SALT_SIZE)
                Crypto.derive(password, salt).useKey { wrappingKey ->
                    salt + Crypto.seal(wrappingKey, key, prefix + PASSWORD + salt)
                }
            }

        private suspend fun sealPayload(key: ByteArray, prefix: ByteArray, payload: ByteArray): ByteArray {
            if (payload.size > MAX_PAYLOAD) throw VaultException(INVALID)
            return guarded(INVALID) { Crypto.seal(key, payload, prefix + BODY) }
        }

        private suspend fun encode(
            key: ByteArray,
            prefix: ByteArray,
            protection: Protection,
            master: ByteArray?,
            platform: ByteArray?,
            body: ByteArray,
            offset: Int = 0,
        ): VaultEnvelope {
            val size = body.size - offset
            val platformOffset = WRAPPERS_OFFSET + (master?.size ?: 0)
            val bytes = ByteArray(platformOffset + (platform?.size ?: 0) + Crypto.OVERHEAD + size)
            prefix.copyInto(bytes)
            bytes[FLAG_OFFSET] = protection.flag
            for (i in 0 until Int.SIZE_BYTES) bytes[LENGTH_OFFSET + i] = (size ushr (24 - 8 * i)).toByte()
            master?.copyInto(bytes, WRAPPERS_OFFSET)
            platform?.copyInto(bytes, platformOffset)
            val envelope = VaultEnvelope(bytes, prefix, protection, master, platform)
            body.copyInto(bytes, envelope.bodyOffset, offset)
            val seal = guarded(INVALID) { Crypto.seal(key, byteArrayOf(), envelope.headerAad()) }
            seal.copyInto(bytes, envelope.headerSize)
            return envelope
        }
    }
}
