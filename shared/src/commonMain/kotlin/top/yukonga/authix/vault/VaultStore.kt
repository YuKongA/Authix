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

    /** Only a missing file means first run. A malformed envelope must never open setup. */
    suspend fun protection(): Protection? = withContext(Dispatchers.Default) {
        read()?.let { VaultEnvelope.parse(it).protection }
    }

    suspend fun create(access: VaultAccess, payload: ByteArray) = session.attempt { epoch ->
        withContext(Dispatchers.Default) {
            if (read() != null) throw VaultException(EXISTS)
            installFresh(epoch, null, access, payload)
        }
    }

    suspend fun verify(access: VaultAccess) = authorize(access)

    suspend fun changePassword(old: String, new: String) = authorize(VaultAccess.Password(old)) { vault, key ->
        vault.changePassword(key, new)
    }

    suspend fun addPassword(device: DeviceKey, password: String) = authorize(VaultAccess.Device(device)) { vault, key ->
        if (vault.protection != Protection.DEVICE) throw VaultException(INVALID)
        vault.changePassword(key, password)
    }

    suspend fun enableDevice(password: String, device: DeviceKey) = authorize(VaultAccess.Password(password)) { vault, key ->
        if (vault.protection != Protection.PASSWORD) throw VaultException(INVALID)
        vault.changeDevice(key, device)
    }

    internal suspend fun rebindDevice(password: String, device: DeviceKey) = authorize(VaultAccess.Password(password)) { vault, key ->
        if (vault.protection != Protection.COMBINED) throw VaultException(INVALID)
        vault.changeDevice(key, device)
    }

    suspend fun disableDevice() = session.update { vault, key ->
        if (vault.protection != Protection.COMBINED) throw VaultException(INVALID)
        replace(vault, vault.changeDevice(key, null))
    }

    /** Crossing the app-lock boundary rotates the data key, not just the wrapping method. */
    suspend fun changeLock(current: VaultAccess, next: VaultAccess) = session.attempt { epoch ->
        val vault = session.snapshot(epoch)
        if ((vault.protection == Protection.AUTOMATIC) == (next is VaultAccess.Automatic)) throw VaultException(INVALID)
        withContext(Dispatchers.Default) {
            vault.unwrap(current).useKey { old ->
                vault.authenticate(old)
                vault.decrypt(old).useKey { payload ->
                    installFresh(epoch, vault, next, payload)
                }
            }
        }
    }

    private suspend fun installFresh(epoch: Long, previous: VaultEnvelope?, access: VaultAccess, payload: ByteArray) {
        guarded(INVALID) { Crypto.random(VaultEnvelope.KEY_SIZE) }.useKey { key ->
            val snapshot = VaultEnvelope.create(key, access, payload)
            session.install(epoch, snapshot, key) { replace(previous, snapshot) }
        }
    }

    suspend fun save(payload: ByteArray) = session.update { vault, key ->
        replace(vault, vault.changePayload(key, payload))
    }

    suspend fun lock() = session.lock()

    suspend fun unlock(access: VaultAccess): ByteArray {
        // Keep ownership across dispatcher hops: cancellation on the return hop
        // must not leak an unclaimed key or payload, or install an unlocked session.
        var key: ByteArray? = null
        var payload: ByteArray? = null
        try {
            session.attempt { epoch ->
                val vault = withContext(Dispatchers.Default) {
                    val snapshot = VaultEnvelope.parse(read() ?: throw VaultException(INVALID))
                    val candidate = snapshot.unwrap(access)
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
        access: VaultAccess,
        change: (suspend (VaultEnvelope, ByteArray) -> VaultEnvelope)? = null,
    ) = session.attempt { epoch ->
        val vault = session.snapshot(epoch)
        withContext(Dispatchers.Default) {
            vault.unwrap(access).useKey { key ->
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
