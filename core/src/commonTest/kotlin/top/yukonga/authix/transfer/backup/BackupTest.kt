package top.yukonga.authix.transfer.backup

import kotlinx.coroutines.test.runTest
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.accounts.AccountCodec
import top.yukonga.authix.accounts.AccountRepository
import top.yukonga.authix.accounts.InvalidAccounts
import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.crypto.Crypto
import top.yukonga.authix.otp.Otp
import top.yukonga.authix.otp.codeAt
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason
import top.yukonga.authix.vault.DeviceKey
import top.yukonga.authix.vault.Protection
import top.yukonga.authix.vault.VaultAccess
import top.yukonga.authix.vault.VaultException
import top.yukonga.authix.vault.VaultFile
import top.yukonga.authix.vault.VaultStore
import top.yukonga.authix.vault.useKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BackupTest {
    private val password = " 独立备份口令 "
    private val accounts = listOf(
        Account(Otp("服务", "test@example.invalid", ByteArray(32) { it.toByte() }, Algorithm.SHA256, 8, 60), "工作"),
        Account(Otp("服务", "test@example.invalid", ByteArray(64) { (it + 1).toByte() }, Algorithm.SHA512, 6, 45), "个人"),
    )

    @Test fun independentExportsAuthenticateTheWholeHeaderAndOnlyWrapAccountRecords() = runTest {
        val original = AccountCodec.encode(accounts)
        val first = BackupV1.encode(accounts, password)
        val second = BackupV1.encode(accounts, password)
        assertFalse(first.copyOfRange(16, 32).contentEquals(second.copyOfRange(16, 32)))
        assertFalse(first.copyOfRange(32, 44).contentEquals(second.copyOfRange(32, 44)))
        assertFalse(first.copyOfRange(44, first.size).contentEquals(second.copyOfRange(44, second.size)))
        for (file in listOf(first, second)) {
            val text = file.decodeToString()
            assertFalse(text.contains(password))
            assertFalse(text.contains(accounts.first().otp.name))
            val restored = BackupV1.decode(file, password)
            assertTrue(original.contentEquals(AccountCodec.encode(restored)))
            restored.forEach(Account::clear)
        }
        Crypto.derive(password, first.copyOfRange(16, 32)).useKey { key ->
            val plain = Crypto.open(key, first.copyOfRange(32, first.size), first.copyOfRange(0, 32))
            assertTrue(plain.contentEquals(original))
        }
        assertTrue(original.contentEquals(AccountCodec.encode(accounts)))
    }

    @Test fun rejectsUnsupportedHeadersEvenWhenCorrectlySealed() = runTest {
        val salt = ByteArray(16) { it.toByte() }
        // AUTHIXB, version 1, 600000 iterations, 36 sealed bytes for an empty list.
        val header = "4155544849584201000927c000000024".hexToByteArray() + salt
        val empty = AccountCodec.encode(emptyList())
        Crypto.derive(password, salt).useKey { key ->
            suspend fun frame(aad: ByteArray, payload: ByteArray = empty) = aad + Crypto.seal(key, payload, aad)
            assertTrue(BackupV1.decode(frame(header), password).isEmpty())
            val badHeaders = listOf(
                header.copyOf().apply { this[6] = 'V'.code.toByte() },
                header.copyOf().apply { this[7] = 2 },
                header.copyOf().apply { fill(0, 8, 12) },
                header.copyOf().apply { this[11]-- },
                header.copyOf().apply { fill(-1, 8, 12) },
                header.copyOf().apply { this[8] = 127 },
                header.copyOf().apply { fill(-1, 12, 16) },
                header.copyOf().apply { this[15]++ },
            )
            for (bad in badHeaders) rejected(Reason.BACKUP_INVALID) { BackupV1.decode(frame(bad), password) }
            val overCount = empty.copyOf().apply {
                this[6] = 16
                this[7] = 1
            }
            val badPayload = frame(header, overCount)
            rejected(Reason.BACKUP_INVALID) { BackupV1.decode(badPayload, password) }
            // An invalid tag takes precedence over any error from the record parser.
            badPayload[badPayload.lastIndex]++
            rejected(Reason.BACKUP_DECRYPT) { BackupV1.decode(badPayload, password) }
        }
    }

    @Test fun rejectsWrongPasswordTruncationAndTamperingWithoutDisclosingData() = runTest {
        val file = BackupV1.encode(accounts, password)
        rejected(Reason.BACKUP_DECRYPT) { BackupV1.decode(file, password.trim()) }
        rejected(Reason.BACKUP_DECRYPT) { BackupV1.decode(file, "") }
        rejected(Reason.BACKUP_ENCRYPT) { BackupV1.encode(accounts, "") }
        rejected(Reason.BACKUP_INVALID) { BackupV1.decode(byteArrayOf(), password) }
        rejected(Reason.BACKUP_INVALID) { BackupV1.decode(file.copyOf(file.lastIndex), password) }
        rejected(Reason.BACKUP_INVALID) { BackupV1.decode(file + 0, password) }
        // Salt, nonce, ciphertext and tag.
        for (offset in listOf(16, 32, 44, file.lastIndex)) {
            val damaged = file.copyOf().apply { this[offset]++ }
            rejected(Reason.BACKUP_DECRYPT) { BackupV1.decode(damaged, password) }
        }
    }

    @Test fun enforcesRecordAndByteLimitsWithoutProducingAnUnreadableBackup() = runTest {
        // 4096 records of 2048 bytes each, less the 8 bytes used by the list header.
        fun otp(length: Int) = Otp("I".repeat(512), "N".repeat(length), ByteArray(1024) { 1 })
        val full = otp(468)
        val records = MutableList(4096) { i ->
            Account(if (i == 0) otp(460) else full, id = i.toString(16).padStart(32, '0'))
        }
        val file = BackupV1.encode(records, password)
        assertEquals(BackupV1.MAX_BYTES, file.size)
        val restored = BackupV1.decode(file, password)
        assertEquals(records.map { it.id }, restored.map { it.id })
        restored.forEach(Account::clear)
        val oversized = file.copyOf(file.size + 1).apply { this[15]++ }
        rejected(Reason.BACKUP_INVALID) { BackupV1.decode(oversized, password) }
        records[0] = Account(otp(461), id = records[0].id)
        assertEquals(InvalidAccounts.Reason.SIZE, assertFailsWith<InvalidAccounts> { AccountCodec.encode(records) }.reason)
        assertEquals(InvalidAccounts.Reason.COUNT, assertFailsWith<InvalidAccounts> { AccountCodec.encode(records + accounts.first()) }.reason)
        assertEquals(InvalidAccounts.Reason.FORMAT, assertFailsWith<InvalidAccounts> { AccountCodec.decode(byteArrayOf(1)) }.reason)
        rejected(Reason.BACKUP_SIZE_LIMIT) { BackupV1.encode(records, password) }
        rejected(Reason.BACKUP_COUNT_LIMIT) { BackupV1.encode(records + accounts.first(), password) }
        rejected(Reason.BACKUP_INVALID_IDS) { BackupV1.encode(accounts + accounts.first(), password) }
        rejected(Reason.BACKUP_INVALID_IDS) { BackupV1.encode(listOf(Account(full, id = "broken")), password) }
    }

    @Test fun coldRestoreDoesNotCarryOverMasterOrDeviceWrapper() = runTest {
        val source = VaultStore(MemoryFile())
        AccountRepository(source).save(accounts, createWith = VaultAccess.Password("源设备主密码"))
        val device = object : DeviceKey {
            private val deviceKey = Crypto.random(32)
            override suspend fun wrap(key: ByteArray, aad: ByteArray) = Crypto.seal(deviceKey, key, aad)
            override suspend fun unwrap(wrapped: ByteArray, aad: ByteArray) = Crypto.open(deviceKey, wrapped, aad)
        }
        source.enableDevice("源设备主密码", device)
        assertEquals(Protection.COMBINED, source.protection())
        source.lock()
        val live = AccountRepository(source).read(source.unlock(VaultAccess.Device(device)))
        val file = BackupV1.encode(live, password)
        live.forEach(Account::clear)
        source.lock()

        val destination = MemoryFile()
        val target = VaultStore(destination)
        val imported = BackupV1.decode(file, password)
        AccountRepository(target).save(imported, createWith = VaultAccess.Password("新设备主密码"))
        imported.forEach(Account::clear)
        target.lock()
        val cold = VaultStore(destination)
        assertEquals(Protection.PASSWORD, cold.protection())
        assertFailsWith<VaultException> { cold.unlock(VaultAccess.Device(device)) }
        assertFailsWith<VaultException> { cold.unlock(VaultAccess.Password("源设备主密码")) }
        assertFailsWith<VaultException> { cold.unlock(VaultAccess.Password(password)) }
        val restored = AccountRepository(cold).read(cold.unlock(VaultAccess.Password("新设备主密码")))
        assertTrue(AccountCodec.encode(accounts).contentEquals(AccountCodec.encode(restored)))
        accounts.forEachIndexed { index, account ->
            val rollover = account.otp.period * 1000L
            for (instant in listOf(rollover - 1, rollover)) {
                assertTrue(account.otp.codeAt(instant) == restored[index].otp.codeAt(instant))
            }
        }
    }

    private inline fun rejected(reason: Reason, block: () -> Unit) {
        val failure = assertFailsWith<TransferFailure> { block() }
        assertEquals(reason, failure.reason)
        assertEquals(reason.name, failure.message)
        assertNull(failure.cause)
    }

    private class MemoryFile : VaultFile {
        private var contents: ByteArray? = null
        override fun read() = contents
        override suspend fun replace(expected: ByteArray?, replacement: ByteArray): Boolean {
            if (!contents.contentEquals(expected)) return false
            contents = replacement
            return true
        }
    }
}
