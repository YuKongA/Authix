package top.yukonga.authix.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.test.runTest
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.accounts.AccountCodec
import top.yukonga.authix.otp.Otp
import top.yukonga.authix.resources.Res
import top.yukonga.authix.resources.transfer_backup_write
import top.yukonga.authix.transfer.BackupInput
import top.yukonga.authix.transfer.BackupOutput
import top.yukonga.authix.transfer.TransferFailure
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
        override var autoPrompt = true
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

    @Test fun interruptedPasswordCheckPromptsOnceOnReturnButSystemPromptDoesNotLoop() = runTest {
        val state = AuthixState(this, VaultStore(TestFile()), { 0L }, preferences, autoKey) {}
        suspend fun settle() { coroutineContext[Job]!!.children.toList().joinAll() }
        state.resume()
        state.start()
        settle()
        state.setup(VaultAccess.Password(password))
        settle()
        state.lock()
        settle()

        // Leave before the queued password check completes. The immediate lock cancels it.
        state.unlock(VaultAccess.Password(password))
        state.hide()
        state.leave()
        settle()
        state.resume()
        assertEquals(Page.LOCKED, state.page)
        assertTrue(state.takeUnlockPrompt())
        assertFalse(state.takeUnlockPrompt())

        state.hide()
        state.leave(devicePromptActive = true)
        settle()
        state.resume()
        assertEquals(Page.LOCKED, state.page)
        assertFalse(state.takeUnlockPrompt())
    }

    @Test fun editsAndReorderingSurvivePausesButReleaseOnExitAndLock() = runTest {
        val state = AuthixState(this, VaultStore(TestFile()), { 0L }, preferences, autoKey) {}
        suspend fun settle() { coroutineContext[Job]!!.children.toList().joinAll() }
        state.resume()
        state.start()
        settle()
        state.setup(state.automatic)
        settle()
        val first = Account(Otp("", "A", byteArrayOf(1)), "全部")
        val second = Account(Otp("", "B", byteArrayOf(2)), "工作")
        state.update(listOf(first, second))
        settle()
        state.selectGroup("全部")
        state.edit(first.id)
        val draft = assertNotNull(state.draft)
        draft.name.setTextAndPlaceCursorAtEnd("draft")
        draft.secret.setTextAndPlaceCursorAtEnd("JBSWY3DP")
        state.hide()
        state.resume()
        state.go(Page.QR_AUTH)
        state.back()
        assertEquals("draft", state.draft?.name?.text.toString())
        assertEquals(5, draft.account().otp.secret.size)
        state.back()
        assertNull(state.draft)
        assertTrue(draft.secret.text.isEmpty())
        assertEquals("A", state.accounts.first().otp.name)
        state.go(Page.REORDER)
        assertTrue(state.moveAccount(second.id, 0))
        state.hide()
        state.resume()
        assertEquals(second.id, state.order.first().id)
        state.update(state.order)
        assertFalse(state.moveAccount(first.id, 0))
        settle()
        assertTrue(state.order.isEmpty())
        assertEquals(listOf(second.id, first.id), state.accounts.map { it.id })
        assertEquals("全部", state.selectedGroup)
        state.update(listOf(second))
        settle()
        assertNull(state.selectedGroup)
        state.edit(null)
        val pending = assertNotNull(state.draft)
        pending.secret.setTextAndPlaceCursorAtEnd("JBSWY3DP")
        state.lock()
        assertNull(state.draft)
        assertTrue(pending.secret.text.isEmpty())
        settle()
        assertEquals(Page.HOME, state.page)
        assertEquals(second.id, state.accounts.single().id)
    }

    @Test fun conflictChoiceSurvivesRecreationAndFreezesDuringImport() = runTest {
        val state = AuthixState(this, VaultStore(TestFile()), { 0L }, preferences, autoKey) {}
        suspend fun settle() { coroutineContext[Job]!!.children.toList().joinAll() }
        val existing = Account(Otp("", "same", byteArrayOf(1)))
        val other = Account(Otp("", "same", byteArrayOf(2)))
        val backup = BackupV1.encode(listOf(other), passphrase)
        state.resume()
        state.start()
        settle()
        state.setup(state.automatic)
        settle()
        state.update(listOf(existing))
        settle()
        suspend fun previewConflict() {
            state.selectedFile(state.epoch, BackupInput { backup.copyOf() })
            state.restore(passphrase)
            settle()
            assertEquals(Page.IMPORT, state.page)
        }
        previewConflict()
        state.keepConflict(other.id, true)
        state.hide()
        state.resume()
        assertEquals(setOf(other.id), state.conflicts)
        state.back()
        previewConflict()
        assertTrue(state.conflicts.isEmpty())
        state.keepConflict(other.id, true)
        state.confirmImport()
        state.keepConflict(other.id, false)
        assertEquals(setOf(other.id), state.conflicts)
        settle()
        assertEquals(listOf(existing.id, other.id), state.accounts.map { it.id })
        assertTrue(state.conflicts.isEmpty())
    }

    @Test fun pendingFreshRestoreCannotCreateAnEmptyVaultAndCanBeCancelled() = runTest {
        val file = TestFile()
        val state = AuthixState(this, VaultStore(file), { 0L }, preferences, autoKey) {}
        suspend fun settle() { coroutineContext[Job]!!.children.toList().joinAll() }
        state.resume()
        state.start()
        settle()
        val request = state.epoch
        state.hide()
        state.leave()
        settle()
        val input = BackupInput { error("wait for a passphrase") }
        state.selectedFile(request, input)
        state.resume()
        assertTrue(state.fileWaiting)
        state.setup(state.automatic)
        settle()
        assertNull(file.contents)
        state.cancelFile()
        assertFalse(state.fileWaiting)
        assertEquals(Page.CREATE, state.page)
        state.selectedFile(request, input)
        state.continueFile()
        assertEquals(Page.RESTORE, state.page)
        assertNull(file.contents)
    }

    @Test fun extendedCountdownUsesWholeUnitsIncludingTheLastSecond() {
        assertEquals(RemainingTime(null, null, 1, 40), remainingTime(100))
        assertEquals(RemainingTime(null, 1, 0, 0), remainingTime(3600))
        assertEquals(RemainingTime(1, 2, 3, 4), remainingTime(93784))
        assertEquals(RemainingTime(null, null, null, 1), remainingTime(1))
    }

    @Test fun freshRestoreCanSkipTheAppLockAndReopenWithoutPassword() = runTest {
        val original = Account(Otp("Example", "device", byteArrayOf(3, 4)))
        val backup = BackupV1.encode(listOf(original), passphrase)
        val file = TestFile()
        fun controller() = AuthixState(this, VaultStore(file), { 0L }, preferences, autoKey) { error("unexpected copy") }
        suspend fun settle() { coroutineContext[Job]!!.children.toList().joinAll() }
        val state = controller()
        state.resume()
        state.start()
        settle()
        state.selectedFile(state.epoch, BackupInput { backup.copyOf() })
        state.restore(passphrase)
        settle()
        state.confirmImport()
        state.setup(state.automatic)
        settle()
        assertEquals(original.id, state.accounts.single().id)
        state.hide()
        state.leave()
        settle()
        assertTrue(state.accounts.isEmpty())
        val reopened = controller()
        reopened.start()
        settle()
        reopened.resume()
        settle()
        assertEquals(Page.HOME, reopened.page)
        assertContentEquals(byteArrayOf(3, 4), reopened.accounts.single().otp.secret)
        reopened.go(Page.SETTINGS)
        reopened.go(Page.LOCK_SETUP)
        reopened.setup(VaultAccess.Password(password))
        settle()
        reopened.lock()
        settle()
        assertEquals(Page.LOCKED, reopened.page)
        assertTrue(reopened.accounts.isEmpty())
        reopened.unlock(VaultAccess.Password(password))
        settle()
        assertEquals(original.id, reopened.accounts.single().id)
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

    @Test fun returningAfterBackgroundWriteSkipsExpiredBackupAuthorization() = runTest {
        val state = AuthixState(this, VaultStore(TestFile()), { 0L }, preferences, autoKey) { error("Unexpected copy") }
        suspend fun settle() { coroutineContext[Job]!!.children.toList().joinAll() }
        state.resume()
        state.start()
        settle()
        state.setup(state.automatic)
        settle()
        state.go(Page.SETTINGS)
        for (failure in listOf(false, true)) {
            state.go(Page.BACKUP_START)
            state.selectedFile(state.epoch, BackupOutput {
                state.hide()
                if (failure) throw TransferFailure(TransferFailure.Reason.BACKUP_WRITE)
            })
            state.authorizeBackup(state.automatic)
            settle()
            state.writeBackup(passphrase)
            settle()
            state.resume()
            assertEquals(if (failure) Page.BACKUP_START else Page.BACKUP_DONE, state.page)
            assertEquals(if (failure) Res.string.transfer_backup_write else null, state.error)
            state.back()
            assertEquals(Page.SETTINGS, state.page)
        }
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
