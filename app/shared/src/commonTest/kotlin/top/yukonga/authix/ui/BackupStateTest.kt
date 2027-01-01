package top.yukonga.authix.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.accounts.AccountCodec
import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.crypto.Crypto
import top.yukonga.authix.otp.Otp
import top.yukonga.authix.resources.Res
import top.yukonga.authix.resources.account_file_write
import top.yukonga.authix.resources.device_key_lost
import top.yukonga.authix.resources.device_setup_failed
import top.yukonga.authix.resources.transfer_backup_write
import top.yukonga.authix.security.DeviceFailure
import top.yukonga.authix.transfer.AccountInput
import top.yukonga.authix.transfer.AccountOutput
import top.yukonga.authix.transfer.BackupInput
import top.yukonga.authix.transfer.BackupOutput
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.backup.BackupV1
import top.yukonga.authix.transfer.plain.AccountFiles
import top.yukonga.authix.transfer.plain.AccountFormat
import top.yukonga.authix.transfer.plain.FileIssue
import top.yukonga.authix.vault.DeviceKey
import top.yukonga.authix.vault.VaultAccess
import top.yukonga.authix.vault.VaultFile
import top.yukonga.authix.vault.VaultStore
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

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
        override var crossAxisInterception = true
        override var allowScreenshots = false
        override var showEditSecret = false
        override var showNextCode = false
        override var showIcons = false
        override var tapToCopy = true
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

    @Test fun systemOverlayDoesNotGrantForegroundAccessOrExtendTheLockDeadline() = runTest {
        var now = 0L
        preferences.lockDelay = 30_000L
        val state = AuthixState(this, VaultStore(TestFile()), { now }, preferences, autoKey) { error("Unexpected copy") }
        suspend fun settle() {
            coroutineContext[Job]!!.children.toList().joinAll()
        }
        state.resume()
        state.start()
        settle()
        state.setup(VaultAccess.Password(password))
        settle()
        state.selectTab(HomeTab.SETTINGS)
        state.windowFocusChanged(focused = false, systemUi = false)
        assertEquals(AppDisplay.FOREGROUND, state.display)
        assertTrue(state.visible)
        state.windowFocusChanged(focused = true, systemUi = false)
        assertEquals(AppDisplay.FOREGROUND, state.display)
        state.windowFocusChanged(focused = false, systemUi = true)
        assertEquals(AppDisplay.SYSTEM_OVERLAY, state.display)
        state.hide(systemUi = true)
        state.windowFocusChanged(focused = true, systemUi = false)
        assertEquals(AppDisplay.SYSTEM_OVERLAY, state.display)
        assertFalse(state.visible)
        state.resume()
        assertTrue(state.onSettings)
        state.hide()
        assertEquals(AppDisplay.HIDDEN, state.display)
        state.resume()

        state.hide(systemUi = true)
        state.leave()
        state.windowFocusChanged(focused = true, systemUi = false)
        assertEquals(AppDisplay.HIDDEN, state.display)
        now = 29_999L
        state.resume()
        assertTrue(state.onSettings)
        val request = state.epoch
        state.hide(systemUi = true)
        state.leave()
        now += 30_000L
        state.resume()
        settle()
        assertEquals(Page.LOCKED, state.page)
        state.selectedFile(request, AccountInput { error("A stale picker must not read without consent") })
        assertTrue(state.fileWaiting)
        state.hide(systemUi = true)
        state.lock()
        settle()
        assertEquals(AppDisplay.HIDDEN, state.display)
        assertFalse(state.fileWaiting)
    }

    @Test fun automaticVaultFinishesOpeningWhenFocusReturnsWithoutAnotherResume() = runTest {
        val file = TestFile()
        fun controller() = AuthixState(this, VaultStore(file), { 0L }, preferences, autoKey) {}
        suspend fun settle() {
            coroutineContext[Job]!!.children.toList().joinAll()
        }
        val state = controller()
        state.resume()
        state.start()
        settle()
        state.setup(state.automatic)
        settle()
        state.hide()
        state.leave()
        settle()

        val reopened = controller()
        reopened.resume()
        reopened.start()
        reopened.windowFocusChanged(focused = false, systemUi = true)
        settle()
        assertEquals(AppDisplay.SYSTEM_OVERLAY, reopened.display)
        assertEquals(Page.LOCKED, reopened.page)
        reopened.windowFocusChanged(focused = true, systemUi = false)
        settle()
        assertTrue(reopened.onAccounts)
    }

    @Test fun interruptedPasswordCheckPromptsOnceOnReturnButSystemPromptDoesNotLoop() = runTest {
        val state = AuthixState(this, VaultStore(TestFile()), { 0L }, preferences, autoKey) {}
        suspend fun settle() {
            coroutineContext[Job]!!.children.toList().joinAll()
        }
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
        suspend fun settle() {
            coroutineContext[Job]!!.children.toList().joinAll()
        }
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
        assertTrue(state.onAccounts)
        assertEquals(second.id, state.accounts.single().id)
    }

    @Test fun conflictChoiceSurvivesRecreationAndFreezesDuringImport() = runTest {
        val state = AuthixState(this, VaultStore(TestFile()), { 0L }, preferences, autoKey) {}
        suspend fun settle() {
            coroutineContext[Job]!!.children.toList().joinAll()
        }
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
        suspend fun settle() {
            coroutineContext[Job]!!.children.toList().joinAll()
        }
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

    @Test fun invalidDeviceKeyDuringSetupDoesNotReportLossOfAnExistingVault() = runTest {
        val unavailable = object : DeviceKey {
            override suspend fun wrap(key: ByteArray, aad: ByteArray): ByteArray = throw DeviceFailure(DeviceFailure.Problem.INVALIDATED)
            override suspend fun unwrap(wrapped: ByteArray, aad: ByteArray): ByteArray = throw DeviceFailure(DeviceFailure.Problem.INVALIDATED)
        }
        val file = TestFile()
        val state = AuthixState(this, VaultStore(file), { 0L }, preferences, autoKey) {}
        suspend fun settle() {
            coroutineContext[Job]!!.children.toList().joinAll()
        }
        state.resume()
        state.start()
        settle()
        state.setup(VaultAccess.Device(unavailable))
        settle()
        assertEquals(Res.string.device_setup_failed, state.error)
        assertNull(file.contents)
        state.setup(VaultAccess.Device(autoKey))
        settle()
        state.lock()
        settle()
        state.unlock(VaultAccess.Device(unavailable))
        settle()
        assertEquals(Res.string.device_key_lost, state.error)
        assertEquals(Page.LOCKED, state.page)
    }

    @Test fun freshRestoreCanSkipTheAppLockAndReopenWithoutPassword() = runTest {
        val original = Account(Otp("Example", "device", byteArrayOf(3, 4)))
        val backup = BackupV1.encode(listOf(original), passphrase)
        val file = TestFile()
        fun controller() = AuthixState(this, VaultStore(file), { 0L }, preferences, autoKey) { error("unexpected copy") }
        suspend fun settle() {
            coroutineContext[Job]!!.children.toList().joinAll()
        }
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
        assertTrue(reopened.onAccounts)
        assertContentEquals(byteArrayOf(3, 4), reopened.accounts.single().otp.secret)
        reopened.selectTab(HomeTab.SETTINGS)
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

    @Test fun plainImportPreviewsBeforeCreatingOrMergingAndClearsAbandonedKeys() = runTest {
        val file = TestFile()
        val state = AuthixState(this, VaultStore(file), { 0L }, preferences, autoKey) {}
        suspend fun settle() {
            coroutineContext[Job]!!.children.toList().joinAll()
        }
        state.resume()
        state.start()
        settle()
        state.selectedFile(state.epoch, AccountInput { "name,secret\nbad,NOT!".encodeToByteArray() })
        settle()
        assertEquals(listOf(FileIssue(2, FileIssue.Reason.KEY)), state.preview!!.fileIssues)
        state.confirmImport()
        assertEquals(Page.IMPORT, state.page)
        assertNull(file.contents)
        state.back()
        val csv = "name,secret,group\nfirst,MY,work".encodeToByteArray()
        state.selectedFile(state.epoch, AccountInput { csv })
        settle()
        assertTrue(csv.all { it == 0.toByte() })
        assertEquals(Page.IMPORT, state.page)
        assertNull(file.contents)
        val abandoned = state.preview!!.rows.single().account
        assertContentEquals(byteArrayOf(102), abandoned.otp.secret)
        state.back()
        assertContentEquals(byteArrayOf(0), abandoned.otp.secret)
        assertNull(file.contents)

        state.selectedFile(state.epoch, AccountInput { """[{"name":"first","secret":"MY","group":"work"},{"name":"bad","secret":"!"}]""".encodeToByteArray() })
        settle()
        assertEquals(listOf(FileIssue(2, FileIssue.Reason.KEY)), state.preview!!.fileIssues)
        state.confirmImport()
        assertEquals(Page.RESTORE_SETUP, state.page)
        assertNull(file.contents)
        state.setup(state.automatic)
        settle()
        assertEquals("work", state.accounts.single().group)
        val original = file.contents
        state.selectedFile(state.epoch, AccountInput { "name,secret\na,MY\nb,NOT!".encodeToByteArray() })
        settle()
        assertNull(state.error)
        assertEquals(listOf(FileIssue(3, FileIssue.Reason.KEY)), state.preview!!.fileIssues)
        assertEquals("a", state.preview!!.rows.single().account.otp.name)
        assertSame(original, file.contents)
        state.back()
        state.selectedFile(state.epoch, AccountInput { "name,secret\nfirst,MY\nfirst,MZXW6\nsecond,MY".encodeToByteArray() })
        settle()
        assertSame(original, file.contents)
        state.keepConflict(state.preview!!.rows[1].account.id, true)
        state.confirmImport()
        settle()
        assertEquals(listOf("first", "first", "second"), state.accounts.map { it.otp.name })
        assertContentEquals(byteArrayOf(102), state.accounts[0].otp.secret)
        assertContentEquals("foo".encodeToByteArray(), state.accounts[1].otp.secret)
    }

    @Test fun plainExportReauthorizesAfterPickerAndWipesBothSuccessfulAndFailedWrites() = runTest {
        val state = AuthixState(this, VaultStore(TestFile()), { 0L }, preferences, autoKey) {}
        suspend fun settle() {
            coroutineContext[Job]!!.children.toList().joinAll()
        }
        state.resume()
        state.start()
        settle()
        state.setup(VaultAccess.Password(password))
        settle()
        state.update(listOf(Account(Otp("service", "name", byteArrayOf(102)))))
        settle()
        state.selectTab(HomeTab.SETTINGS)
        state.go(Page.EXPORT_START)
        val request = state.epoch
        state.hide()
        state.leave()
        settle()
        var borrowed: ByteArray? = null
        var saved: ByteArray? = null
        state.selectedFile(
            request,
            AccountOutput(AccountFormat.JSON) {
                borrowed = it
                saved = it.copyOf()
            },
        )
        state.resume()
        state.unlock(VaultAccess.Password(password))
        settle()
        assertTrue(state.fileWaiting)
        state.continueFile()
        assertEquals(Page.EXPORT_AUTH, state.page)
        assertEquals(AccountFormat.JSON, state.exportFormat)
        state.exportAccounts(VaultAccess.Password("incorrect"))
        settle()
        assertNull(borrowed)
        assertEquals(Page.EXPORT_AUTH, state.page)
        state.exportAccounts(VaultAccess.Password(password))
        settle()
        assertEquals(Page.EXPORT_DONE, state.page)
        assertTrue(assertNotNull(borrowed).all { it == 0.toByte() })
        val restored = AccountFiles.decode(assertNotNull(saved)).accounts.single()
        assertContentEquals(byteArrayOf(102), restored.otp.secret)
        state.back()
        assertTrue(state.onAccounts)

        state.selectTab(HomeTab.SETTINGS)
        state.go(Page.EXPORT_START)
        state.selectedFile(state.epoch, AccountOutput(AccountFormat.CSV) { error("Canceled export must not write") })
        state.back()
        assertTrue(state.onSettings)
        assertNull(state.exportFormat)
        state.go(Page.EXPORT_START)
        borrowed = null
        state.selectedFile(
            state.epoch,
            AccountOutput(AccountFormat.CSV) {
                borrowed = it
                throw TransferFailure(TransferFailure.Reason.ACCOUNT_FILE_WRITE)
            },
        )
        state.exportAccounts(VaultAccess.Password(password))
        settle()
        assertEquals(Page.EXPORT_START, state.page)
        assertEquals(Res.string.account_file_write, state.error)
        assertNull(state.exportFormat)
        assertTrue(assertNotNull(borrowed).all { it == 0.toByte() })
    }

    @Test fun lateProviderFailureCannotReopenExportAfterLock() = runTest {
        val state = AuthixState(this, VaultStore(TestFile()), { 0L }, preferences, autoKey) {}
        suspend fun settle() {
            coroutineContext[Job]!!.children.toList().joinAll()
        }
        state.resume()
        state.start()
        settle()
        state.setup(VaultAccess.Password(password))
        settle()
        state.update(listOf(Account(Otp("service", "one", byteArrayOf(102)))))
        settle()
        state.go(Page.EXPORT_START)
        val writing = CompletableDeferred<ByteArray>()
        val pending = CompletableDeferred<Unit>()
        state.selectedFile(
            state.epoch,
            AccountOutput(AccountFormat.JSON) { bytes ->
                writing.complete(bytes)
                withContext(NonCancellable) { pending.await() }
                throw TransferFailure(TransferFailure.Reason.ACCOUNT_FILE_WRITE)
            },
        )
        state.exportAccounts(VaultAccess.Password(password))
        val borrowed = writing.await()
        val export = coroutineContext[Job]!!.children.single()
        state.hide()
        state.leave()
        coroutineContext[Job]!!.children.filter { it != export }.toList().joinAll()
        state.resume()
        pending.complete(Unit)
        export.join()
        assertEquals(Page.LOCKED, state.page)
        assertNull(state.error)
        assertNull(state.exportFormat)
        assertTrue(borrowed.all { it == 0.toByte() })
        state.back()
        assertEquals(Page.LOCKED, state.page)
    }

    @Test fun immediateLockRequiresNewConsentAndExportAuthorization() = runTest {
        val store = VaultStore(TestFile())
        val state = AuthixState(this, store, { 0L }, preferences, autoKey) { error("Unexpected copy") }
        suspend fun settle() {
            coroutineContext[Job]!!.children.toList().joinAll()
        }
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
        state.windowFocusChanged(focused = false, systemUi = false)
        state.windowFocusChanged(focused = true, systemUi = false)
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
        assertTrue(state.onAccounts)
        state.selectTab(HomeTab.SETTINGS)
        state.go(Page.PASSWORD)
        state.lock()
        settle()
        state.back()
        assertEquals(Page.LOCKED, state.page)
        assertTrue(BackupV1.decode(assertNotNull(written), passphrase).isEmpty())
    }

    @Test fun returningAfterBackgroundWriteSkipsExpiredBackupAuthorization() = runTest {
        val state = AuthixState(this, VaultStore(TestFile()), { 0L }, preferences, autoKey) { error("Unexpected copy") }
        suspend fun settle() {
            coroutineContext[Job]!!.children.toList().joinAll()
        }
        state.resume()
        state.start()
        settle()
        state.setup(state.automatic)
        settle()
        state.selectTab(HomeTab.SETTINGS)
        for (failure in listOf(false, true)) {
            state.go(Page.BACKUP_START)
            state.selectedFile(
                state.epoch,
                BackupOutput {
                    state.hide()
                    if (failure) throw TransferFailure(TransferFailure.Reason.BACKUP_WRITE)
                },
            )
            state.authorizeBackup(state.automatic)
            settle()
            state.writeBackup(passphrase)
            settle()
            state.resume()
            assertEquals(if (failure) Page.BACKUP_START else Page.BACKUP_DONE, state.page)
            assertEquals(if (failure) Res.string.transfer_backup_write else null, state.error)
            state.back()
            assertTrue(state.onSettings)
        }
    }

    @Test fun cancelledPreviewDoesNotCreateAVaultAndFreshRestorePreservesDuplicateTokens() = runTest {
        val input = listOf("work", "personal").map { Account(Otp("issuer", "alice", byteArrayOf(1, 2)), it) }
        val encrypted = BackupV1.encode(input, passphrase)
        val file = TestFile()
        val state = AuthixState(this, VaultStore(file), { 0L }, preferences, autoKey) { error("Unexpected copy") }
        suspend fun settle() {
            coroutineContext[Job]!!.children.toList().joinAll()
        }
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
        assertTrue(state.onAccounts)
        val cold = AccountCodec.decode(VaultStore(file).unlock(VaultAccess.Password(password)))
        assertEquals(input.map { it.id }, cold.map { it.id })
        assertEquals(listOf("work", "personal"), cold.map { it.group })
        cold.forEach { assertContentEquals(byteArrayOf(1, 2), it.otp.secret) }
    }

    @Test fun screenshotAndNextCodePreferencesPersist() = runTest {
        val state = AuthixState(this, VaultStore(TestFile()), { 0L }, preferences, autoKey) { error("Unexpected copy") }
        suspend fun settle() {
            coroutineContext[Job]!!.children.toList().joinAll()
        }
        assertFalse(state.allowScreenshots)
        assertFalse(state.showEditSecret)
        assertFalse(state.showNextCode)
        state.changeAllowScreenshots(true)
        state.changeShowEditSecret(true)
        state.changeShowNextCode(true)
        assertTrue(state.allowScreenshots)
        assertTrue(preferences.allowScreenshots)
        assertTrue(state.showEditSecret)
        assertTrue(preferences.showEditSecret)
        assertTrue(state.showNextCode)
        assertTrue(preferences.showNextCode)

        state.resume()
        state.start()
        settle()
        state.setup(VaultAccess.Password(password))
        settle()
        val account = Account.manual(null, "Example", "alice", "JBSWY3DPEHPK3PXP", "", Algorithm.SHA1, 6, "30")
        state.update(listOf(account))
        settle()
        state.edit(account.id)
        assertEquals("JBSWY3DPEHPK3PXP", state.draft?.secret?.text?.toString())
        assertTrue(state.draft?.revealSecret == true)
        state.back()

        state.changeAllowScreenshots(false)
        state.changeShowEditSecret(false)
        state.changeShowNextCode(false)
        assertFalse(state.allowScreenshots)
        assertFalse(preferences.allowScreenshots)
        assertFalse(state.showEditSecret)
        assertFalse(preferences.showEditSecret)
        assertFalse(state.showNextCode)
        assertFalse(preferences.showNextCode)
        state.edit(account.id)
        assertEquals("", state.draft?.secret?.text?.toString())
        assertFalse(state.draft?.revealSecret == true)
    }

    @Test fun tapToCopyDefaultsOnAndGatesClipboardAccess() = runTest {
        var copied: String? = null
        val state = AuthixState(this, VaultStore(TestFile()), { 0L }, preferences, autoKey) { copied = it }
        suspend fun settle() {
            coroutineContext[Job]!!.children.toList().joinAll()
        }
        assertTrue(state.tapToCopy)
        assertTrue(preferences.tapToCopy)

        state.resume()
        state.start()
        settle()
        state.setup(VaultAccess.Password(password))
        settle()
        val account = Account.manual(null, "Example", "alice", "JBSWY3DPEHPK3PXP", "", Algorithm.SHA1, 6, "30")
        state.update(listOf(account))
        settle()

        state.copy(account)
        settle()
        assertEquals(6, assertNotNull(copied).length)

        copied = null
        state.changeTapToCopy(false)
        assertFalse(state.tapToCopy)
        assertFalse(preferences.tapToCopy)
        state.copy(account)
        settle()
        assertNull(copied)

        state.changeTapToCopy(true)
        assertTrue(state.tapToCopy)
        assertTrue(preferences.tapToCopy)
        state.copy(account)
        settle()
        assertEquals(6, assertNotNull(copied).length)
    }

    @Test fun pendingAccountImportOpensPreviewDirectlyAfterUnlock() = runTest {
        val state = AuthixState(this, VaultStore(TestFile()), { 0L }, preferences, autoKey) { error("Unexpected copy") }
        suspend fun settle() {
            coroutineContext[Job]!!.children.toList().joinAll()
        }
        state.resume()
        state.start()
        settle()
        state.setup(VaultAccess.Password(password))
        settle()
        val request = state.epoch
        state.hide(systemUi = true)
        state.leave()
        settle()
        assertEquals(Page.LOCKED, state.page)
        var readCount = 0
        state.selectedFile(
            request,
            AccountInput {
                readCount++
                "name,secret\nalice,MY\n".encodeToByteArray()
            },
        )
        assertTrue(state.fileWaiting)
        assertEquals(0, readCount)
        state.resume()
        state.unlock(VaultAccess.Password(password))
        settle()
        assertFalse(state.fileWaiting)
        assertEquals(1, readCount)
        assertEquals(Page.IMPORT, state.page)
        assertEquals("alice", assertNotNull(state.preview).rows.single().account.otp.name)
        state.back()
        assertTrue(state.onAccounts)
    }
}
