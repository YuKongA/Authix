@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package top.yukonga.authix.storage

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.test.runTest
import platform.posix.mkdtemp
import platform.posix.rmdir
import platform.posix.unlink
import top.yukonga.authix.vault.Protection
import top.yukonga.authix.vault.VaultAccess
import top.yukonga.authix.vault.VaultStore
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PosixVaultFileTest {
    @Test fun posixVaultFilePersistsAcrossColdReopenOnLinuxNative() = runTest {
        val template = "/tmp/authix-posix-vault-XXXXXX".encodeToByteArray() + 0.toByte()
        val dir = template.usePinned { mkdtemp(it.addressOf(0))?.toKString() } ?: error("mkdtemp failed")
        try {
            val store = VaultStore(PosixVaultFile(dir))
            assertNull(store.protection())
            val payload = "linux-native-vault-payload".encodeToByteArray()
            store.create(VaultAccess.Password("LinuxNativeTestPass"), payload)
            store.lock()

            val reopened = VaultStore(PosixVaultFile(dir))
            assertEquals(Protection.PASSWORD, reopened.protection())
            assertContentEquals(payload, reopened.unlock(VaultAccess.Password("LinuxNativeTestPass")))
        } finally {
            unlink("$dir/authix.vault")
            unlink("$dir/authix.vault.new")
            rmdir(dir)
        }
    }
}
