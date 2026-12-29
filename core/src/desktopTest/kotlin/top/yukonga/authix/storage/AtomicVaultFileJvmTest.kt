package top.yukonga.authix.storage

import kotlinx.coroutines.test.runTest
import top.yukonga.authix.vault.Protection
import top.yukonga.authix.vault.VaultAccess
import top.yukonga.authix.vault.VaultStore
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AtomicVaultFileJvmTest {
    @Test fun atomicVaultFilePersistsAcrossColdReopen() = runTest {
        val dir = Files.createTempDirectory("authix-vault-jvm").toFile()
        try {
            val store = VaultStore(AtomicVaultFile(dir))
            assertNull(store.protection())
            val payload = "desktop-vault-payload".encodeToByteArray()
            store.create(VaultAccess.Password("DesktopTestPassword"), payload)
            store.lock()

            val reopened = VaultStore(AtomicVaultFile(dir))
            assertEquals(Protection.PASSWORD, reopened.protection())
            assertContentEquals(payload, reopened.unlock(VaultAccess.Password("DesktopTestPassword")))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun verifiedDocumentRoundTripsEmptyDestination() = runTest {
        var backing = ByteArray(0)
        val payload = "verified-backup-bytes".encodeToByteArray()
        writeVerifiedDocument(
            data = payload,
            encrypted = true,
            read = { ByteArrayInputStream(backing) },
            write = {
                object : ByteArrayOutputStream() {
                    override fun close() {
                        super.close()
                        backing = toByteArray()
                    }
                }
            },
        )
        assertContentEquals(payload, readBoundedDocument(1024) { ByteArrayInputStream(backing) })
    }
}
