package top.yukonga.authix

import android.os.Process
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.yukonga.authix.storage.AtomicVaultFile
import top.yukonga.authix.vault.VaultException
import top.yukonga.authix.vault.VaultException.Reason
import top.yukonga.authix.vault.VaultFile
import top.yukonga.authix.vault.VaultAccess
import top.yukonga.authix.vault.Protection
import top.yukonga.authix.vault.VaultStore
import java.io.File
import java.io.FileDescriptor
import java.io.IOException
import java.nio.file.Files

class VaultFileTest {
    private val password = "Authix 主密码设备测试"
    private val changed = "Authix 新密码设备测试"
    private val original = "first-vault-test@example.invalid".encodeToByteArray()
    private val replacement = "second-vault-test@example.invalid".encodeToByteArray()

    @Test fun rekeySurvivesColdStartWithoutDeviceCredentials() = privateDirectory { dir ->
        val marker = "vault-test-${dir.name}"
        Log.i("VaultFileTest", marker)
        val store = VaultStore(AtomicVaultFile(dir))
        assertNull(store.protection())
        store.create(VaultAccess.Password(password), original)
        store.lock()
        val cold = VaultStore(AtomicVaultFile(dir))
        assertEquals(Protection.PASSWORD, cold.protection())
        assertArrayEquals(original, cold.unlock(VaultAccess.Password(password)))
        cold.changePassword(password, changed)
        cold.lock()
        val reopened = VaultStore(AtomicVaultFile(dir))
        rejected(Reason.INVALID) { reopened.unlock(VaultAccess.Password(password)) }
        assertArrayEquals(original, reopened.unlock(VaultAccess.Password(changed)))
        assertPrivate(checkNotNull(dir.listFiles()).single().readBytes().decodeToString())
        assertPrivateLogs(marker)
    }

    @Test fun failedPartialWriteDoesNotReplaceTheOldFile() = privateDirectory { dir ->
        VaultStore(AtomicVaultFile(dir)).create(VaultAccess.Password(password), original)
        val target = checkNotNull(dir.listFiles()).single()
        val initial = target.readBytes()
        val diskFull = AtomicVaultFile(dir, FileDescriptor::sync) { output, bytes ->
            output.write(bytes, 0, bytes.size / 2)
            throw IOException("No space left")
        }
        val store = VaultStore(diskFull)
        store.unlock(VaultAccess.Password(password))
        rejected(Reason.STORAGE) { store.save(replacement) }
        assertArrayEquals(initial, target.readBytes())
        assertArrayEquals(original, VaultStore(AtomicVaultFile(dir)).unlock(VaultAccess.Password(password)))
    }

    @Test fun failedSyncCannotChangeThePassword() = privateDirectory { dir ->
        VaultStore(AtomicVaultFile(dir)).create(VaultAccess.Password(password), original)
        val initial = checkNotNull(dir.listFiles()).single().readBytes()
        val syncFailure = AtomicVaultFile(dir, sync = { throw IOException("Sync failed") })
        val store = VaultStore(syncFailure)
        store.unlock(VaultAccess.Password(password))
        rejected(Reason.STORAGE) { store.changePassword(password, changed) }
        assertArrayEquals(initial, checkNotNull(dir.listFiles()).single().readBytes())
        val reopened = VaultStore(AtomicVaultFile(dir))
        rejected(Reason.INVALID) { reopened.unlock(VaultAccess.Password(changed)) }
        assertArrayEquals(original, reopened.unlock(VaultAccess.Password(password)))
    }

    @Test fun restartOnEachSideOfRenameYieldsOneCompleteSnapshot() = privateDirectory { dir ->
        VaultStore(AtomicVaultFile(dir)).create(VaultAccess.Password(password), original)
        val committed = checkNotNull(dir.listFiles()).single()
        lateinit var staged: File
        lateinit var candidate: ByteArray
        val interrupted = AtomicVaultFile(dir, sync = { descriptor ->
            descriptor.sync()
            staged = checkNotNull(dir.listFiles()).single { it != committed }
            candidate = staged.readBytes()
            throw IOException("Interrupted before rename")
        })
        val store = VaultStore(interrupted)
        store.unlock(VaultAccess.Password(password))
        rejected(Reason.STORAGE) { store.save(replacement) }
        assertPrivate(candidate.decodeToString())
        // Recreate the exact on-disk state left by process death, without running finally.
        staged.writeBytes(candidate)
        val before = VaultStore(AtomicVaultFile(dir))
        assertArrayEquals(original, before.unlock(VaultAccess.Password(password)))
        before.save(replacement)
        val after = VaultStore(AtomicVaultFile(dir))
        assertArrayEquals(replacement, after.unlock(VaultAccess.Password(password)))
        assertEquals(committed, checkNotNull(dir.listFiles()).single())
        assertPrivate(committed.readBytes().decodeToString())
    }

    @Test fun damagedOrUnreadableStorageIsNotFirstRun() = privateDirectory { dir ->
        val store = VaultStore(AtomicVaultFile(dir))
        store.create(VaultAccess.Password(password), original)
        store.lock()
        val target = checkNotNull(dir.listFiles()).single()
        target.writeBytes(byteArrayOf(0))
        rejected(Reason.INVALID) { store.protection() }
        rejected(Reason.INVALID) { store.unlock(VaultAccess.Password(password)) }
        rejected(Reason.EXISTS) { store.create(VaultAccess.Password(changed), replacement) }
        assertArrayEquals(byteArrayOf(0), target.readBytes())
        target.writeBytes(ByteArray(VaultFile.MAX_BYTES + 1))
        rejected(Reason.STORAGE) { store.protection() }
        rejected(Reason.STORAGE) { store.create(VaultAccess.Password(changed), replacement) }
    }

    private fun privateDirectory(block: suspend (File) -> Unit) = runTest {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = Files.createTempDirectory(context.noBackupFilesDir.toPath(), "vault-test-").toFile()
        try {
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    private suspend fun rejected(reason: Reason, operation: suspend () -> Unit) {
        try {
            operation()
            error("Expected vault failure")
        } catch (failure: VaultException) {
            assertEquals(reason, failure.reason)
            assertEquals(reason.name, failure.message)
            assertTrue(failure.cause == null)
        }
    }

    private fun assertPrivate(text: String) {
        assertFalse(text.contains(password))
        assertFalse(text.contains(changed))
        assertFalse(text.contains(original.decodeToString()))
        assertFalse(text.contains(replacement.decodeToString()))
    }

    private fun assertPrivateLogs(marker: String) {
        val logs = ProcessBuilder("logcat", "-d", "--pid=${Process.myPid()}", "-v", "raw").start()
        var sawMarker = false
        logs.inputStream.bufferedReader().useLines { lines ->
            lines.forEach { line ->
                if (line.contains(marker)) sawMarker = true
                assertPrivate(line)
            }
        }
        assertEquals(0, logs.waitFor())
        assertTrue(sawMarker)
    }
}
