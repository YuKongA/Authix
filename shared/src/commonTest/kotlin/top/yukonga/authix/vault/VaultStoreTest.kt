package top.yukonga.authix.vault

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import top.yukonga.authix.crypto.Crypto
import top.yukonga.authix.vault.VaultException.Reason
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VaultStoreTest {
    private val password = " 测试主密码 "
    private val payload = "保险库测试账户@example.invalid".encodeToByteArray()
    private val replacement = "另一组测试数据".encodeToByteArray()

    @Test fun createLockAndColdStart() = runTest {
        val file = MemoryFile()
        val store = VaultStore(file)
        assertFalse(store.exists())
        assertFalse(store.hasDevice())
        failure(Reason.INVALID) { store.create("", payload) }
        assertNull(file.contents)
        store.create(password, payload)
        val first = file.bytes
        assertTrue(store.exists())
        assertFalse(first.decodeToString().contains(password))
        assertFalse(first.decodeToString().contains(payload.decodeToString()))
        failure(Reason.EXISTS) { store.create(password, replacement) }
        failure(Reason.INVALID) { store.verify(password.trim()) }
        store.verify(password)
        store.lock()
        failure(Reason.LOCKED) { store.save(replacement) }
        failure(Reason.LOCKED) { store.verify(password) }
        val cold = VaultStore(file)
        failure(Reason.INVALID) { cold.unlock(password.trim()) }
        failure(Reason.LOCKED) { cold.save(replacement) }
        assertContentEquals(first, file.contents)
        assertContentEquals(payload, cold.unlock(password))
        cold.save(payload)
        assertFalse(first.contentEquals(file.contents))
        cold.save(replacement)
        assertContentEquals(replacement, VaultStore(file).unlock(password))
    }

    @Test fun changingPasswordsRewrapsOnlyTheKeyAndKeepsDeviceAccess() = runTest {
        val file = MemoryFile()
        val store = VaultStore(file)
        val device = TestDevice()
        store.create(password, payload)
        val initial = file.bytes
        failure(Reason.INVALID) { store.enableDevice("wrong", device) }
        assertNull(device.borrowed)
        store.enableDevice(password, device)
        assertTrue(checkNotNull(device.borrowed).all { it == 0.toByte() })
        val enabled = file.bytes
        assertTrue(store.hasDevice())
        failure(Reason.INVALID) { store.changePassword("wrong", "new") }
        failure(Reason.INVALID) { store.changePassword(password, "") }
        assertContentEquals(enabled, file.contents)
        store.changePassword(password, "new")
        val changed = file.bytes
        assertFalse(enabled.copyOfRange(29, 45).contentEquals(changed.copyOfRange(29, 45)))
        val sealedSize = Crypto.OVERHEAD + payload.size
        assertContentEquals(initial.copyOfRange(initial.size - sealedSize, initial.size),
            changed.copyOfRange(changed.size - sealedSize, changed.size))
        store.lock()
        failure(Reason.INVALID) { store.unlock(password) }
        assertContentEquals(payload, store.unlockWithDevice(device))
        assertTrue(checkNotNull(device.returned).all { it == 0.toByte() })
        store.verifyWithDevice(device)
        store.verify("new")
        store.disableDevice()
        store.lock()
        assertFalse(store.hasDevice())
        failure(Reason.INVALID) { store.unlockWithDevice(device) }
        assertContentEquals(payload, store.unlock("new"))
    }

    @Test fun rejectsMalformedFileAndCrossVaultWrappersWithoutRepairingIt() = runTest {
        val file = MemoryFile()
        val other = MemoryFile()
        val device = TestDevice()
        for (target in listOf(file, other)) {
            val store = VaultStore(target)
            store.create(password, payload)
            store.enableDevice(password, device)
            store.lock()
        }
        val original = file.bytes
        val store = VaultStore(file)
        suspend fun reject(bytes: ByteArray) {
            file.contents = bytes
            failure(Reason.INVALID) { store.unlock(password) }
            failure(Reason.LOCKED) { store.save(replacement) }
            assertContentEquals(bytes, file.contents)
        }
        // Type, version, ID, flags, length, master tag, device tag, header tag,
        // payload ciphertext, payload tag. Both wrappers must be authenticated.
        for (index in listOf(0, 7, 8, 24, 25, 104, 164, 192, 205, original.lastIndex)) {
            reject(original.copyOf().apply { this[index] = (this[index].toInt() xor 2).toByte() })
        }
        reject(original.copyOf(original.size - 1))
        reject(original + 0.toByte())
        reject(byteArrayOf())
        reject(original.copyOf().also { other.bytes.copyInto(it, 29, 29, 105) })
        failure(Reason.INVALID) { store.unlockWithDevice(device) }
        reject(original.copyOf().also { other.bytes.copyInto(it, 105, 105, 165) })
        failure(Reason.EXISTS) { store.create(password, replacement) }
    }

    @Test fun deviceRefusalDoesNotDisableTheMasterOrGrantAccess() = runTest {
        val file = MemoryFile()
        val store = VaultStore(file)
        val device = TestDevice()
        val denied = object : DeviceKey by device {
            override suspend fun wrap(key: ByteArray, aad: ByteArray): ByteArray = throw CancellationException()
            override suspend fun unwrap(wrapped: ByteArray, aad: ByteArray): ByteArray = throw DeviceInvalidated()
        }
        val wrongKey = object : DeviceKey by device {
            override suspend fun unwrap(wrapped: ByteArray, aad: ByteArray) = ByteArray(32)
            override suspend fun wrap(key: ByteArray, aad: ByteArray) = ByteArray(59)
        }
        store.create(password, payload)
        val first = file.bytes
        assertFailsWith<CancellationException> { store.enableDevice(password, denied) }
        failure(Reason.INVALID) { store.enableDevice(password, wrongKey) }
        assertContentEquals(first, file.contents)
        store.enableDevice(password, device)
        val enabled = file.bytes
        failure(Reason.INVALID) { store.verifyWithDevice(wrongKey) }
        store.lock()
        assertFailsWith<DeviceInvalidated> { store.unlockWithDevice(denied) }
        failure(Reason.INVALID) { store.unlockWithDevice(wrongKey) }
        failure(Reason.LOCKED) { store.save(replacement) }
        assertContentEquals(enabled, file.contents)
        assertContentEquals(payload, store.unlock(password))
    }

    @Test fun callerCancellationAndLockBothInvalidatePendingAuthentication() = runTest {
        val file = MemoryFile()
        val store = VaultStore(file)
        val device = TestDevice()
        val wrapping = CompletableDeferred<ByteArray>()
        val opening = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val slow = object : DeviceKey by device {
            override suspend fun wrap(key: ByteArray, aad: ByteArray): ByteArray {
                wrapping.complete(key)
                resume.await()
                return device.wrap(key, aad)
            }
            override suspend fun unwrap(wrapped: ByteArray, aad: ByteArray): ByteArray {
                opening.complete(Unit)
                resume.await()
                return device.unwrap(wrapped, aad)
            }
        }
        store.create(password, payload)
        val bind = launch { store.enableDevice(password, slow) }
        val borrowed = wrapping.await()
        bind.cancelAndJoin()
        assertTrue(borrowed.all { it == 0.toByte() })
        assertFalse(store.hasDevice())
        store.enableDevice(password, device)
        store.lock()
        val attempt = async { store.unlockWithDevice(slow) }
        opening.await()
        store.lock()
        resume.complete(Unit)
        assertFailsWith<CancellationException> { attempt.await() }
        failure(Reason.LOCKED) { store.save(replacement) }
        assertContentEquals(payload, store.unlockWithDevice(device))
    }

    @Test fun staleAuthorizationCannotUndoAnEdit() = runTest {
        val file = MemoryFile()
        val store = VaultStore(file)
        val device = TestDevice()
        val entered = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val slow = object : DeviceKey by device {
            override suspend fun wrap(key: ByteArray, aad: ByteArray): ByteArray {
                entered.complete(Unit)
                resume.await()
                return device.wrap(key, aad)
            }
        }
        store.create(password, payload)
        val binding = launch { failure(Reason.STALE) { store.enableDevice(password, slow) } }
        entered.await()
        store.save(replacement)
        resume.complete(Unit)
        binding.join()
        assertFalse(store.hasDevice())
        val second = VaultStore(file)
        assertContentEquals(replacement, second.unlock(password))
        second.save(payload)
        failure(Reason.STALE) { store.save(replacement) }
        failure(Reason.STALE) { store.verify(password) }
        assertContentEquals(payload, VaultStore(file).unlock(password))
    }

    @Test fun storageErrorsAreSanitizedAndLeaveTheCommittedSnapshotUsable() = runTest {
        val file = MemoryFile()
        val store = VaultStore(file)
        file.readError = IllegalStateException(password)
        failure(Reason.STORAGE) { store.exists() }
        failure(Reason.STORAGE) { store.create(password, payload) }
        file.readError = null
        file.writeError = IllegalStateException(payload.decodeToString())
        failure(Reason.STORAGE) { store.create(password, payload) }
        failure(Reason.LOCKED) { store.save(payload) }
        file.writeError = null
        store.create(password, payload)
        val first = file.bytes
        file.writeError = IllegalStateException(password)
        failure(Reason.STORAGE) { store.changePassword(password, "new") }
        failure(Reason.STORAGE) { store.save(replacement) }
        assertContentEquals(first, file.contents)
        assertContentEquals(payload, VaultStore(file).unlock(password))
        file.writeError = null
        store.save(replacement)
        assertContentEquals(replacement, VaultStore(file).unlock(password))
    }

    @Test fun payloadLimitAppliesBeforeCreationAndDuringUpdates() = runTest {
        val file = MemoryFile()
        val store = VaultStore(file)
        val limit = 8 * 1024 * 1024
        val oversized = ByteArray(limit + 1)
        failure(Reason.INVALID) { store.create(password, oversized) }
        assertFalse(store.exists())
        val maximum = ByteArray(limit).apply { this[lastIndex] = 1 }
        store.create(password, maximum)
        failure(Reason.INVALID) { store.save(oversized) }
        assertTrue(maximum.contentEquals(VaultStore(file).unlock(password)))
    }

    private inline fun failure(reason: Reason, block: () -> Unit) {
        val error = assertFailsWith<VaultException> { block() }
        assertEquals(reason, error.reason)
        assertEquals(reason.name, error.message)
        assertNull(error.cause)
    }

    private class MemoryFile : VaultFile {
        var contents: ByteArray? = null
        val bytes get() = checkNotNull(contents)
        var readError: Exception? = null
        var writeError: Exception? = null
        override fun read(): ByteArray? {
            readError?.let { throw it }
            return contents
        }
        override suspend fun replace(expected: ByteArray?, replacement: ByteArray): Boolean {
            if (!contents.contentEquals(expected)) return false
            writeError?.let { throw it }
            contents = replacement
            return true
        }
    }

    private class DeviceInvalidated : Exception()

    private class TestDevice : DeviceKey {
        private val deviceKey = Crypto.random(32)
        var borrowed: ByteArray? = null
        var returned: ByteArray? = null
        override suspend fun wrap(key: ByteArray, aad: ByteArray): ByteArray {
            borrowed = key
            return Crypto.seal(deviceKey, key, aad)
        }
        override suspend fun unwrap(wrapped: ByteArray, aad: ByteArray): ByteArray =
            Crypto.open(deviceKey, wrapped, aad).also { returned = it }
    }
}
