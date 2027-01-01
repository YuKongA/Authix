package top.yukonga.authix

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.accounts.AccountCodec
import top.yukonga.authix.accounts.AccountRepository
import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.otp.Otp
import top.yukonga.authix.otp.codeAt
import top.yukonga.authix.storage.AtomicVaultFile
import top.yukonga.authix.storage.writeVerifiedDocument
import top.yukonga.authix.transfer.ImportPreview
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.backup.BackupV1
import top.yukonga.authix.vault.Protection
import top.yukonga.authix.vault.VaultAccess
import top.yukonga.authix.vault.VaultException
import top.yukonga.authix.vault.VaultException.Reason
import top.yukonga.authix.vault.VaultStore
import java.io.File
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import top.yukonga.authix.transfer.TransferFailure.Reason as TransferReason

class RestoreDeviceTest {
    private val backup = "独立文件测试口令"
    private val original = "源保险库测试密码"
    private val replacement = "新保险库测试密码"
    private val portable = listOf(
        Account(Otp("甲", "a@example.invalid", ByteArray(32) { it.toByte() }, Algorithm.SHA256, 8, 60), "工作"),
        Account(Otp("乙", "b@example.invalid", ByteArray(64) { (it + 1).toByte() }, Algorithm.SHA512, 8, 45), "个人"),
    )
    private val local = Account(Otp("本机", "c@example.invalid", byteArrayOf(7, 6, 5)))

    @Test fun onlyTheEncryptedDocumentCrossesBetweenIndependentStores() = isolated { root ->
        val sourceFile = AtomicVaultFile(File(root, "source").apply { check(mkdir()) })
        val destination = File(root, "destination").apply { check(mkdir()) }
        val source = VaultStore(sourceFile)
        AccountRepository(source).save(portable, createWith = VaultAccess.Password(original))
        val initial = checkNotNull(sourceFile.read())
        source.lock()
        val live = AccountRepository(source).read(source.unlock(VaultAccess.Password(original)))
        val document = File(root, "transfer.authix")
        document.writeBytes(BackupV1.encode(live, backup))
        live.forEach(Account::clear)
        source.lock()

        val target = VaultStore(AtomicVaultFile(destination))
        val restored = BackupV1.decode(document.readBytes(), backup)
        assertNull(target.protection())
        AccountRepository(target).save(restored, createWith = VaultAccess.Password(replacement))
        restored.forEach(Account::clear)
        target.lock()
        val cold = VaultStore(AtomicVaultFile(destination))
        assertEquals(Protection.PASSWORD, cold.protection())
        refused(Reason.INVALID) { cold.unlock(VaultAccess.Password(original)) }
        refused(Reason.INVALID) { cold.unlock(VaultAccess.Password(backup)) }
        val reopened = AccountRepository(cold).read(cold.unlock(VaultAccess.Password(replacement)))
        assertTrue(AccountCodec.encode(portable).contentEquals(AccountCodec.encode(reopened)))
        portable.forEachIndexed { index, account ->
            val rollover = account.otp.period * 1000L
            for (instant in listOf(rollover - 1, rollover)) {
                assertTrue(account.otp.codeAt(instant) == reopened[index].otp.codeAt(instant))
            }
        }
        assertTrue(initial.contentEquals(sourceFile.read()))
    }

    @Test fun failedCancelledOrLockedImportLeavesExistingVaultUntouched() = isolated { dir ->
        val storage = AtomicVaultFile(dir)
        val store = VaultStore(storage)
        val repository = AccountRepository(store)
        val current = listOf(local)
        repository.save(current, createWith = VaultAccess.Password(original))
        val initial = checkNotNull(storage.read())
        val file = BackupV1.encode(portable, backup)
        suspend fun preview(bytes: ByteArray, password: String) = ImportPreview(ImportPreview.Source.BACKUP, current, BackupV1.decode(bytes, password))
        suspend fun reject(reason: TransferReason, bytes: ByteArray, password: String = backup) {
            try {
                preview(bytes, password)
                error("Invalid backup reached preview")
            } catch (failure: TransferFailure) {
                assertEquals(reason, failure.reason)
                assertTrue(initial.contentEquals(storage.read()))
            }
        }
        reject(TransferReason.BACKUP_DECRYPT, file, original)
        reject(TransferReason.BACKUP_INVALID, file.copyOf(file.lastIndex))
        reject(TransferReason.BACKUP_DECRYPT, file.copyOf().apply { this[lastIndex]++ })
        reject(TransferReason.BACKUP_INVALID, file.copyOf().apply { this[7] = 2 })
        reject(TransferReason.BACKUP_INVALID, file.copyOf().apply { this[8] = 127 })
        val cancelled = preview(file, backup)
        cancelled.release()
        assertTrue(cancelled.rows.all { row -> row.account.otp.secret.all { it == 0.toByte() } })
        val pending = preview(file, backup)
        store.lock()
        refused(Reason.LOCKED) { repository.save(pending.merge(current, emptySet())) }
        pending.release()
        assertTrue(initial.contentEquals(storage.read()))
        assertTrue(AccountCodec.encode(current).contentEquals(VaultStore(AtomicVaultFile(dir)).unlock(VaultAccess.Password(original))))
    }

    @Test fun incompletePlaintextIsClearedButExistingFilesAreUntouched() = isolated { dir ->
        val output = File(dir, "accounts.csv")
        val data = "name,secret\na,MY\nb,MZXW6\n".encodeToByteArray()
        output.writeBytes(data)
        suspend fun failWith(reason: TransferReason) {
            try {
                writeVerifiedDocument(data, false, { output.inputStream() }) { mode ->
                    if (mode == "wt") {
                        output.outputStream()
                    } else {
                        object : FileOutputStream(output) {
                            override fun write(bytes: ByteArray, off: Int, len: Int) {
                                super.write(bytes, off, len / 2)
                                if (reason != TransferReason.ACCOUNT_FILE_VERIFY) throw IOException("out of space")
                            }
                        }
                    }
                }
                error("Expected export failure")
            } catch (failure: TransferFailure) {
                assertEquals(reason, failure.reason)
            }
        }
        failWith(TransferReason.FILE_NOT_EMPTY)
        assertTrue(data.contentEquals(output.readBytes()))
        output.writeBytes(byteArrayOf())
        failWith(TransferReason.ACCOUNT_FILE_WRITE)
        assertEquals(0L, output.length())
        failWith(TransferReason.ACCOUNT_FILE_VERIFY)
        assertEquals(0L, output.length())
        writeVerifiedDocument(data, false, { output.inputStream() }) { output.outputStream() }
        assertTrue(data.contentEquals(output.readBytes()))
    }

    @Test fun cancelDuringPlaintextWriteClearsThePartialFile() = runTest {
        val root = InstrumentationRegistry.getInstrumentation().targetContext.noBackupFilesDir
        val document = File.createTempFile("plain-cancel-", ".json", root)
        val started = CompletableDeferred<Unit>()
        try {
            val job = launch {
                val owner = coroutineContext[kotlinx.coroutines.Job]!!
                writeVerifiedDocument(ByteArray(20 * 1024) { 1 }, false, { document.inputStream() }) { mode ->
                    if (mode == "wt") {
                        document.outputStream()
                    } else {
                        object : FileOutputStream(document) {
                            override fun write(bytes: ByteArray, off: Int, len: Int) {
                                super.write(bytes, off, len)
                                started.complete(Unit)
                                owner.cancel()
                            }
                        }
                    }
                }
            }
            started.await()
            job.cancelAndJoin()
            assertEquals(0L, document.length())
        } finally {
            document.delete()
        }
    }

    @Test fun partialWriteNeitherCreatesAnEmptyVaultNorDamagesAnExistingOne() = isolated { dir ->
        val full = AtomicVaultFile(dir, FileDescriptor::sync) { output, bytes ->
            output.write(bytes, 0, bytes.size / 2)
            throw IOException("No space left")
        }
        val target = VaultStore(full)
        val repository = AccountRepository(target)
        val restored = BackupV1.decode(BackupV1.encode(portable, backup), backup)
        refused(Reason.STORAGE) { repository.save(restored, createWith = VaultAccess.Password(replacement)) }
        assertNull(VaultStore(AtomicVaultFile(dir)).protection())
        assertTrue(checkNotNull(dir.listFiles()).isEmpty())

        val current = listOf(local)
        AccountRepository(VaultStore(AtomicVaultFile(dir))).save(current, createWith = VaultAccess.Password(original))
        val live = repository.read(target.unlock(VaultAccess.Password(original)))
        val preview = ImportPreview(ImportPreview.Source.BACKUP, live, restored)
        refused(Reason.STORAGE) { repository.save(preview.merge(live, emptySet())) }
        preview.release()
        assertTrue(AccountCodec.encode(current).contentEquals(VaultStore(AtomicVaultFile(dir)).unlock(VaultAccess.Password(original))))
    }

    @Test fun interruptionBeforeRenamePreservesOriginalAndRetryAppendsOnlyNewRecordsInOrder() = isolated { dir ->
        val duplicate = Account(Otp("共享", "d@example.invalid", byteArrayOf(1, 2, 3)))
        val conflict = Account(Otp(local.otp.issuer, local.otp.name, byteArrayOf(4, 5, 6)))
        val originalRecords = listOf(local, duplicate)
        val incoming = listOf(portable.first(), conflict, duplicate, portable.last())
        val file = BackupV1.encode(incoming, backup)
        AccountRepository(VaultStore(AtomicVaultFile(dir))).save(originalRecords, createWith = VaultAccess.Password(original))
        val committed = checkNotNull(dir.listFiles()).single()
        lateinit var staged: File
        lateinit var candidate: ByteArray
        val interrupted = AtomicVaultFile(dir, sync = { descriptor ->
            descriptor.sync()
            staged = checkNotNull(dir.listFiles()).single { it != committed }
            candidate = staged.readBytes()
            throw IOException("Interrupted before rename")
        })
        suspend fun restore(store: VaultStore) {
            val repository = AccountRepository(store)
            val live = repository.read(store.unlock(VaultAccess.Password(original)))
            assertTrue(AccountCodec.encode(originalRecords).contentEquals(AccountCodec.encode(live)))
            val preview = ImportPreview(ImportPreview.Source.BACKUP, live, BackupV1.decode(file, backup))
            try {
                repository.save(preview.merge(live, emptySet()))
            } finally {
                preview.release()
                store.lock()
            }
        }
        refused(Reason.STORAGE) { restore(VaultStore(interrupted)) }
        // Recreate the staged ciphertext left if the process died before finally ran.
        staged.writeBytes(candidate)
        restore(VaultStore(AtomicVaultFile(dir)))
        val cold = VaultStore(AtomicVaultFile(dir))
        assertTrue(AccountCodec.encode(originalRecords + portable).contentEquals(cold.unlock(VaultAccess.Password(original))))
        assertEquals(committed, checkNotNull(dir.listFiles()).single())
    }

    private fun isolated(test: suspend (File) -> Unit) = runTest {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = Files.createTempDirectory(context.noBackupFilesDir.toPath(), "restore-test-").toFile()
        try {
            test(root)
        } finally {
            root.deleteRecursively()
        }
    }

    private suspend fun refused(reason: Reason, operation: suspend () -> Unit) {
        try {
            operation()
            error("Expected vault failure")
        } catch (failure: VaultException) {
            assertEquals(reason, failure.reason)
        }
    }
}
