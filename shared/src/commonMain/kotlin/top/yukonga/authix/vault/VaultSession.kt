package top.yukonga.authix.vault

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import top.yukonga.authix.vault.VaultException.Reason.LOCKED
import top.yukonga.authix.vault.VaultException.Reason.STALE

class VaultException(val reason: Reason) : Exception(reason.name) {
    enum class Reason { STORAGE, INVALID, LOCKED, EXISTS, STALE }
}

// Limit diagnostic redaction to the crypto provider and storage adapters. A
// DeviceKey reports its own sanitized errors, including prompt cancellation.
internal inline fun <T> guarded(reason: VaultException.Reason, block: () -> T): T = try {
    block()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    throw VaultException(reason)
}

internal inline fun <T> ByteArray.useKey(block: (ByteArray) -> T): T = try {
    block(this)
} finally {
    fill(0)
}

/** Only the commit gate can read or replace the live key. A prompt never holds that gate. */
internal class VaultSession {
    private val gate = Mutex()
    private var generation = 0L
    private var pending: Job? = null
    private var envelope: VaultEnvelope? = null
    private var dataKey: ByteArray? = null

    suspend fun lock() = withContext(NonCancellable) {
        gate.withLock {
            pending?.cancel()
            pending = null
            dataKey?.fill(0)
            dataKey = null
            envelope = null
            generation++
            Unit
        }
    }

    /** Claim one authentication attempt before dispatching any work to the background. */
    suspend fun <T> attempt(block: suspend (Long) -> T): T = coroutineScope {
        val owner = coroutineContext.job
        val epoch = gate.withLock {
            if (pending != null) throw VaultException(STALE)
            pending = owner
            generation
        }
        try {
            block(epoch)
        } finally {
            withContext(NonCancellable) {
                gate.withLock { if (pending === owner) pending = null }
            }
        }
    }

    suspend fun snapshot(epoch: Long): VaultEnvelope = gate.withLock {
        checkEpoch(epoch)
        envelope ?: throw VaultException(LOCKED)
    }

    suspend fun install(
        epoch: Long,
        snapshot: VaultEnvelope,
        key: ByteArray,
        commit: suspend () -> Unit = {},
    ) = gate.withLock {
        checkEpoch(epoch)
        commit()
        currentCoroutineContext().ensureActive()
        dataKey?.fill(0)
        dataKey = key.copyOf()
        envelope = snapshot
        generation++
        Unit
    }

    suspend fun update(
        epoch: Long? = null,
        transform: suspend (VaultEnvelope, ByteArray) -> VaultEnvelope,
    ) = gate.withLock {
        if (epoch != null) checkEpoch(epoch)
        val original = envelope ?: throw VaultException(LOCKED)
        val key = checkNotNull(dataKey)
        withContext(Dispatchers.Default) {
            val next = transform(original, key)
            if (next !== original) {
                envelope = next
                generation++
            }
        }
    }

    private suspend fun checkEpoch(epoch: Long) {
        currentCoroutineContext().ensureActive()
        if (generation != epoch) throw VaultException(STALE)
    }
}
