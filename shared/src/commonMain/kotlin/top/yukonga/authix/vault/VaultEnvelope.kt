package top.yukonga.authix.vault

import top.yukonga.authix.crypto.Crypto
import top.yukonga.authix.vault.VaultException.Reason.INVALID

/**
 * v1: type/version | vault ID | device flag | sealed body size (u32 BE) | salt |
 * password wrap | optional device wrap | authenticated header seal | sealed body.
 * KDF and cipher parameters are fixed by v1, never supplied by the file.
 */
internal class VaultEnvelope private constructor(
    val bytes: ByteArray,
    private val prefix: ByteArray,
    private val master: ByteArray,
    private val device: ByteArray?,
) {
    val hasDevice: Boolean get() = device != null
    private val headerSize = DEVICE_OFFSET + (device?.size ?: 0)
    private val bodyOffset = headerSize + Crypto.OVERHEAD

    suspend fun unwrapPassword(password: String): ByteArray = guarded(INVALID) {
        val salt = master.copyOfRange(0, SALT_SIZE)
        Crypto.derive(password, salt).useKey { key ->
            Crypto.open(key, master.copyOfRange(SALT_SIZE, master.size), prefix + PASSWORD + salt)
        }
    }

    suspend fun unwrapDevice(key: DeviceKey): ByteArray =
        key.unwrap(device?.copyOf() ?: throw VaultException(INVALID), prefix + DEVICE)

    // Authenticate both wrappers, including the absence of a device wrapper. Bind
    // the body tag so a valid header cannot be moved to a different snapshot.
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

    suspend fun changePassword(key: ByteArray, password: String): VaultEnvelope =
        encode(key, prefix, wrapPassword(key, prefix, password), device, bytes, bodyOffset)

    suspend fun changeDevice(key: ByteArray, newDevice: DeviceKey?): VaultEnvelope {
        val wrapped = newDevice?.let { key.copyOf().useKey { copy -> it.wrap(copy, prefix + DEVICE) } }
        if (wrapped != null && wrapped.size != WRAP_SIZE) throw VaultException(INVALID)
        return encode(key, prefix, master, wrapped, bytes, bodyOffset)
    }

    suspend fun changePayload(key: ByteArray, payload: ByteArray): VaultEnvelope =
        encode(key, prefix, master, device, sealPayload(key, prefix, payload))

    companion object {
        private val format = "AUTHIXV\u0001".encodeToByteArray()
        private const val PASSWORD: Byte = 1
        private const val DEVICE: Byte = 2
        private const val BODY: Byte = 3
        private const val HEADER: Byte = 4
        private const val ID_SIZE = 16
        private const val SALT_SIZE = 16
        private const val TAG_SIZE = 16
        const val KEY_SIZE = 32
        private const val WRAP_SIZE = KEY_SIZE + Crypto.OVERHEAD
        private const val FLAG_OFFSET = 8 + ID_SIZE
        private const val LENGTH_OFFSET = FLAG_OFFSET + 1
        private const val MASTER_OFFSET = LENGTH_OFFSET + Int.SIZE_BYTES
        private const val DEVICE_OFFSET = MASTER_OFFSET + SALT_SIZE + WRAP_SIZE
        private const val MIN_SIZE = DEVICE_OFFSET + 2 * Crypto.OVERHEAD
        const val MAX_PAYLOAD = 8 * 1024 * 1024
        const val MAX_SIZE = MIN_SIZE + WRAP_SIZE + MAX_PAYLOAD

        fun parse(bytes: ByteArray): VaultEnvelope {
            if (bytes.size !in MIN_SIZE..MAX_SIZE || format.indices.any { bytes[it] != format[it] }) {
                throw VaultException(INVALID)
            }
            val deviceSize = when (bytes[FLAG_OFFSET].toInt()) {
                0 -> 0
                1 -> WRAP_SIZE
                else -> throw VaultException(INVALID)
            }
            val payloadSize = bytes.size - MIN_SIZE - deviceSize
            if (payloadSize !in 0..MAX_PAYLOAD) throw VaultException(INVALID)
            val size = payloadSize + Crypto.OVERHEAD
            for (i in 0 until Int.SIZE_BYTES) {
                if (bytes[LENGTH_OFFSET + i] != (size ushr (24 - 8 * i)).toByte()) throw VaultException(INVALID)
            }
            return VaultEnvelope(
                bytes, bytes.copyOfRange(0, FLAG_OFFSET), bytes.copyOfRange(MASTER_OFFSET, DEVICE_OFFSET),
                if (deviceSize == 0) null else bytes.copyOfRange(DEVICE_OFFSET, DEVICE_OFFSET + deviceSize),
            )
        }

        suspend fun create(key: ByteArray, password: String, payload: ByteArray): VaultEnvelope {
            if (payload.size > MAX_PAYLOAD) throw VaultException(INVALID)
            val prefix = format + guarded(INVALID) { Crypto.random(ID_SIZE) }
            val master = wrapPassword(key, prefix, password)
            return encode(key, prefix, master, null, sealPayload(key, prefix, payload))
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
            master: ByteArray,
            device: ByteArray?,
            body: ByteArray,
            offset: Int = 0,
        ): VaultEnvelope {
            val size = body.size - offset
            val bytes = ByteArray(DEVICE_OFFSET + (device?.size ?: 0) + Crypto.OVERHEAD + size)
            prefix.copyInto(bytes)
            if (device != null) bytes[FLAG_OFFSET] = 1
            for (i in 0 until Int.SIZE_BYTES) bytes[LENGTH_OFFSET + i] = (size ushr (24 - 8 * i)).toByte()
            master.copyInto(bytes, MASTER_OFFSET)
            device?.copyInto(bytes, DEVICE_OFFSET)
            val envelope = VaultEnvelope(bytes, prefix, master, device)
            body.copyInto(bytes, envelope.bodyOffset, offset)
            val seal = guarded(INVALID) { Crypto.seal(key, byteArrayOf(), envelope.headerAad()) }
            seal.copyInto(bytes, envelope.headerSize)
            return envelope
        }
    }
}
