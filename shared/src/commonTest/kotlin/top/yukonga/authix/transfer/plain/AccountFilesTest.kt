package top.yukonga.authix.transfer.plain

import kotlinx.coroutines.test.runTest
import top.yukonga.authix.accounts.AccountCodec
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

class AccountFilesTest {
    @Test fun preservesAccountDataBetweenFormatsWithoutTransferringLocalIds() = runTest {
        val source = "\uFEFF  [{\"issuer\":\"a,b\",\"name\":\"=user\",\"secret\":\"mzxw 6\",\"algorithm\":\"SHA-256\",\"group\":\"工作\"}]"
            .encodeToByteArray()
        assertEquals(AccountFormat.JSON, AccountFiles.detect(source))
        val first = AccountFiles.decode(AccountFormat.JSON, source).single()
        val csv = AccountFiles.encode(AccountFormat.CSV, listOf(first))
        assertEquals(AccountFormat.CSV, AccountFiles.detect(csv))
        val second = AccountFiles.decode(AccountFormat.CSV, csv).single()
        assertEquals("=user", second.otp.name)
        assertEquals("a,b", second.otp.issuer)
        assertEquals("工作", second.group)
        assertEquals(6, second.otp.digits)
        assertEquals(30, second.otp.period)
        assertEquals("SHA256", second.otp.algorithm.name)
        assertContentEquals("foo".encodeToByteArray(), second.otp.secret)
        assertNotEquals(first.id, second.id)
    }

    @Test fun rejectNonTotpInvalidUtf8OrOversizedInputsWithoutReturningAPartialList() = runTest {
        suspend fun rejected(data: ByteArray, reason: Reason) {
            val failure = assertFailsWith<TransferFailure> { AccountFiles.decode(AccountFiles.detect(data), data) }
            assertEquals(reason, failure.reason)
            assertEquals(reason.name, failure.message)
        }
        rejected("name,secret,type\na,MY,TOTP\nb,MY,HOTP".encodeToByteArray(), Reason.ACCOUNT_FILE_TYPE)
        rejected("""[{"name":"user","secret":"MY","counter":0}]""".encodeToByteArray(), Reason.ACCOUNT_FILE_TYPE)
        rejected("name,secret\na,MY\nb,bad!".encodeToByteArray(), Reason.ACCOUNT_FILE_INVALID)
        rejected("name,secret\n".encodeToByteArray() + byteArrayOf(0xff.toByte(), 44, 77, 89), Reason.ACCOUNT_FILE_INVALID)
        rejected("name,secret\n".encodeToByteArray(), Reason.ACCOUNT_FILE_EMPTY)
        rejected(ByteArray(AccountFiles.MAX_BYTES + 1), Reason.FILE_SIZE_LIMIT)
        rejected(("name,secret\n" + "a,MY\n".repeat(AccountCodec.MAX_COUNT + 1)).encodeToByteArray(), Reason.ACCOUNT_FILE_COUNT)
    }
}
