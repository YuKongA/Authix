package top.yukonga.authix.ui

import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.test.runTest
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.accounts.AccountCodec
import top.yukonga.authix.otp.Otp
import top.yukonga.authix.transfer.BackupInput
import top.yukonga.authix.transfer.BackupOutput
import top.yukonga.authix.transfer.backup.BackupV1
import top.yukonga.authix.vault.VaultFile
import top.yukonga.authix.crypto.Crypto
import top.yukonga.authix.vault.DeviceKey
import top.yukonga.authix.vault.VaultAccess
import top.yukonga.authix.vault.VaultStore
import kotlin.test.*

class BackupStateTest {
    private val autoKey = object : DeviceKey {
        private val secret = Crypto.random(32)
        override suspend fun wrap(key: ByteArray, aad: ByteArray) = Crypto.seal(secret, key, aad)
        override suspend fun unwrap(wrapped: ByteArray, aad: ByteArray) = Crypto.open(secret, wrapped, aad)
    }
    private val password = "Test Master A"
    private val passphrase = "Portable sample password"
    private val preferences = object : Preferences {
        override var lockDelay = 0L
        override var appearance = Appearance.SYSTEM
        override var blur = true
        override var smoothCorners = true
    }
    private class TestFile : VaultFile {
        var contents: ByteArray? = null
        override fun read() = contents
        override suspend fun replace(expected: ByteArray?, replacement: ByteArray): Boolean {
            if (!contents.contentEquals(expected)) return false
            contents = replacement
            return true
        }
    }

    @Test fun immediateLockRequiresNewConsentAndExportAuthorization() = runTest {
        val store = VaultStore(TestFile())
        val state = AuthixState(this, store, { 0L }, preferences, autoKey) { error("Unexpected copy") }
        suspend fun settle() { coroutineContext[Job]!!.children.toList().joinAll() }
        state.resume()
        state.start()
        settle()
        state.setup(VaultAccess.Password(password))
        settle()
        state.go(Page.BACKUP_START)
        val epoch = state.epoch
        state.hide()
        state.leave()
        settle()
        var written: ByteArray? = null
        state.selectedFile(epoch, BackupOutput { written = it })
        state.resume()
        assertEquals(Page.LOCKED, state.page)
        state.unlock(VaultAccess.Password(password))
        settle()
        assertTrue(state.fileWaiting)
        assertNull(written)
        state.continueFile()
        assertEquals(Page.BACKUP_AUTH, state.page)
        state.authorizeBackup(VaultAccess.Password("wrong-password"))
        settle()
        assertEquals(Page.BACKUP_AUTH, state.page)
        assertNull(written)
        state.authorizeBackup(VaultAccess.Password(password))
        settle()
        assertEquals(Page.BACKUP_PASSWORD, state.page)
        state.hide()
        state.resume()
        assertEquals(Page.BACKUP_AUTH, state.page)
        assertNull(written)
        state.authorizeBackup(VaultAccess.Password(password))
        settle()
        state.writeBackup(passphrase)
        settle()
        assertEquals(Page.BACKUP_DONE, state.page)
        state.back()
        assertEquals(Page.HOME, state.page)
        state.go(Page.SETTINGS)
        state.go(Page.PASSWORD)
        state.lock()
        settle()
        state.back()
        assertEquals(Page.LOCKED, state.page)
        assertTrue(BackupV1.decode(assertNotNull(written), passphrase).isEmpty())
    }

    @Test fun cancelledPreviewDoesNotCreateAVaultAndFreshRestorePreservesDuplicateTokens() = runTest {
        val input = listOf("work", "personal").map { Account(Otp("issuer", "alice", byteArrayOf(1, 2)), it) }
        val encrypted = BackupV1.encode(input, passphrase)
        val file = TestFile()
        val state = AuthixState(this, VaultStore(file), { 0L }, preferences, autoKey) { error("Unexpected copy") }
        suspend fun settle() { coroutineContext[Job]!!.children.toList().joinAll() }
        state.start()
        settle()
        state.resume()
        state.selectedFile(state.epoch, BackupInput { encrypted.copyOf() })
        state.restore("incorrect")
        settle()
        assertEquals(Page.RESTORE, state.page)
        assertNull(file.read())
        state.restore(passphrase)
        settle()
        assertEquals(Page.IMPORT, state.page)
        val abandoned = state.preview!!.rows.first().account
        state.back()
        assertContentEquals(byteArrayOf(0, 0), abandoned.otp.secret)
        assertEquals(Page.CREATE, state.page)
        assertNull(file.read())
        state.selectedFile(state.epoch, BackupInput { encrypted.copyOf() })
        state.restore(passphrase)
        settle()
        state.confirmImport()
        assertEquals(Page.RESTORE_SETUP, state.page)
        state.back()
        assertEquals(Page.IMPORT, state.page)
        assertContentEquals(byteArrayOf(1, 2), state.preview!!.rows.first().account.otp.secret)
        state.confirmImport()
        assertNull(file.read())
        state.setup(VaultAccess.Password(password))
        settle()
        assertEquals(Page.HOME, state.page)
        val cold = AccountCodec.decode(VaultStore(file).unlock(VaultAccess.Password(password)))
        assertEquals(input.map { it.id }, cold.map { it.id })
        assertEquals(listOf("work", "personal"), cold.map { it.group })
        cold.forEach { assertContentEquals(byteArrayOf(1, 2), it.otp.secret) }
    }
}
