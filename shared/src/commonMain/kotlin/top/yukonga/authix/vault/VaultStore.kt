package top.yukonga.authix.vault

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import top.yukonga.authix.crypto.Crypto
import top.yukonga.authix.vault.VaultException.Reason.EXISTS
import top.yukonga.authix.vault.VaultException.Reason.INVALID
import top.yukonga.authix.vault.VaultException.Reason.STALE
import top.yukonga.authix.vault.VaultException.Reason.STORAGE

/** A single private snapshot. Only a missing file is null; all other I/O failures throw. */
interface VaultFile {
    fun read(): ByteArray?

    /** Atomically replace only if the file still equals [expected]. A null expectation means create. */
    suspend fun replace(expected: ByteArray?, replacement: ByteArray): Boolean

    companion object {
        const val MAX_BYTES = VaultEnvelope.MAX_SIZE
    }
}

/**
 * Device authentication must authorize the actual AES-GCM operation, not a success callback.
 * Inputs are borrowed for this call only. The returned key is owned and cleared by the store.
 * Implementations run off the main thread and must propagate cancellation and sanitized failures.
 */
interface DeviceKey {
    suspend fun wrap(key: ByteArray, aad: ByteArray): ByteArray
    suspend fun unwrap(wrapped: ByteArray, aad: ByteArray): ByteArray
}

class VaultStore(private val file: VaultFile) {
    private val session = VaultSession()

    suspend fun exists(): Boolean = withContext(Dispatchers.Default) { read() != null }

    suspend fun hasDevice(): Boolean = withContext(Dispatchers.Default) {
        read()?.let { VaultEnvelope.parse(it).hasDevice } ?: false
    }

    suspend fun create(password: String, payload: ByteArray) = session.attempt { epoch ->
        withContext(Dispatchers.Default) {
            if (read() != null) throw VaultException(EXISTS)
            guarded(INVALID) { Crypto.random(VaultEnvelope.KEY_SIZE) }.useKey { key ->
                val snapshot = VaultEnvelope.create(key, password, payload)
                session.install(epoch, snapshot, key) { replace(null, snapshot) }
            }
        }
    }

    suspend fun unlock(password: String): ByteArray = open { it.unwrapPassword(password) }

    suspend fun unlockWithDevice(device: DeviceKey): ByteArray = open { it.unwrapDevice(device) }

    suspend fun verify(password: String) = authorize({ it.unwrapPassword(password) })

    suspend fun verifyWithDevice(device: DeviceKey) = authorize({ it.unwrapDevice(device) })

    suspend fun changePassword(old: String, new: String) = authorize({ it.unwrapPassword(old) }) { vault, key ->
        vault.changePassword(key, new)
    }

    suspend fun enableDevice(password: String, device: DeviceKey) = authorize({ it.unwrapPassword(password) }) { vault, key ->
        vault.changeDevice(key, device)
    }

    suspend fun disableDevice() = session.update { vault, key ->
        if (vault.hasDevice) replace(vault, vault.changeDevice(key, null)) else vault
    }

    suspend fun save(payload: ByteArray) = session.update { vault, key ->
        replace(vault, vault.changePayload(key, payload))
    }

    suspend fun lock() = session.lock()

    private suspend fun open(unwrap: suspend (VaultEnvelope) -> ByteArray): ByteArray {
        // Keep ownership across dispatcher hops: cancellation on the return hop
        // must not leak an unclaimed key or payload, or install an unlocked session.
        var key: ByteArray? = null
        var payload: ByteArray? = null
        try {
            session.attempt { epoch ->
                val vault = withContext(Dispatchers.Default) {
                    val snapshot = VaultEnvelope.parse(read() ?: throw VaultException(INVALID))
                    val candidate = unwrap(snapshot)
                    key = candidate
                    snapshot.authenticate(candidate)
                    payload = snapshot.decrypt(candidate)
                    checkCurrent(snapshot)
                    snapshot
                }
                session.install(epoch, vault, checkNotNull(key))
            }
            return checkNotNull(payload).also { payload = null }
        } finally {
            key?.fill(0)
            payload?.fill(0)
        }
    }

    private suspend fun authorize(
        unwrap: suspend (VaultEnvelope) -> ByteArray,
        change: (suspend (VaultEnvelope, ByteArray) -> VaultEnvelope)? = null,
    ) = session.attempt { epoch ->
        val vault = session.snapshot(epoch)
        withContext(Dispatchers.Default) {
            unwrap(vault).useKey { key ->
                vault.authenticate(key)
                currentCoroutineContext().ensureActive()
                if (change == null) {
                    checkCurrent(vault)
                    session.snapshot(epoch)
                } else {
                    val next = change(vault, key)
                    session.update(epoch) { original, _ -> replace(original, next) }
                }
            }
        }
        Unit
    }

    private fun read(): ByteArray? = guarded(STORAGE) { file.read() }

    private fun checkCurrent(vault: VaultEnvelope) {
        if (!vault.bytes.contentEquals(read())) throw VaultException(STALE)
    }

    private suspend fun replace(previous: VaultEnvelope?, next: VaultEnvelope): VaultEnvelope {
        currentCoroutineContext().ensureActive()
        if (!guarded(STORAGE) { file.replace(previous?.bytes, next.bytes) }) throw VaultException(STALE)
        return next
    }
}
