package top.yukonga.authix.transfer.plain

import kotlinx.coroutines.test.runTest
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.accounts.AccountCodec
import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.otp.Otp
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import top.yukonga.authix.transfer.plain.FileIssue.Reason as Issue

class AccountFilesTest {
    private suspend fun read(text: String) = AccountFiles.decode(text.encodeToByteArray())

    @Test fun preservesAccountDataBetweenFormatsWithoutTransferringLocalIds() = runTest {
        val source = read("\uFEFF  [{\"issuer\":\"a,b\",\"name\":\"=user\",\"secret\":\"mzxw 6\",\"algorithm\":\"SHA-256\",\"group\":\"工作\"}]")
        assertEquals(AccountFormat.JSON, source.format)
        val first = source.accounts.single()
        for (format in AccountFormat.entries) {
            val data = AccountFiles.encode(format, source.accounts)
            assertFalse(first.id in data.decodeToString())
            val decoded = AccountFiles.decode(data)
            assertEquals(format, decoded.format)
            val second = decoded.accounts.single()
            assertEquals("=user", second.otp.name)
            assertEquals("a,b", second.otp.issuer)
            assertEquals(if (format == AccountFormat.TXT) "" else "工作", second.group)
            assertEquals(6, second.otp.digits)
            assertEquals(30, second.otp.period)
            assertEquals(Algorithm.SHA256, second.otp.algorithm)
            assertContentEquals("foo".encodeToByteArray(), second.otp.secret)
            assertNotEquals(first.id, second.id)
        }
    }

    @Test fun bitwardenAndroidDecodesEscapedLabelsAndRejectsConflictingParameters() = runTest {
        val prefix = "folder,favorite,type,name,login_uri,login_totp\n"
        val url = "otpauth://totp/A%26amp%3BB%3Aa%26%2339%3Bb?secret=MY&issuer=A%26B&algorithm=SHA512"
        val result = read(prefix + ",,1,A&B,,$url,A&B,45,8\n,,1,A&B,,$url&period=30,A&B,45,8")
        val entry = result.accounts.single().otp
        assertEquals("A&B", entry.issuer)
        assertEquals("a'b", entry.name)
        assertEquals(8, entry.digits)
        assertEquals(45, entry.period)
        assertEquals(Algorithm.SHA512, entry.algorithm)
        assertEquals(listOf(FileIssue(3, Issue.CONFLICT)), result.issues)
    }

    @Test fun supportsMissingBitwardenUriLabelsAndPlainKeysButNeverReadsPasswords() = runTest {
        val result = read(
            """{"encrypted":false,"items":[
            {"type":1,"name":"Example","login":{"username":"alice","totp":"otpauth://totp/?secret=MY"}},
            {"type":1,"name":"Second","login":{"username":"bob","totp":"MZXW6","password":"do not import"}},
            {"type":1,"name":"Ignore","login":{"password":"MY","username":"unrelated"}},
            {"type":1,"name":"No login","login":{"totp":"otpauth://totp/No%20login?secret=MY&issuer=No%20login"}},
            {"type":1,"name":"Reject","login":{"totp":"steam://MY"}}
        ]}""",
        )
        assertEquals(1, result.skipped)
        assertEquals(listOf("alice", "bob", "No login"), result.accounts.map { it.otp.name })
        assertEquals("Example", result.accounts.first().otp.issuer)
        assertContentEquals("foo".encodeToByteArray(), result.accounts[1].otp.secret)
        assertEquals(listOf(FileIssue(5, Issue.TYPE)), result.issues)
    }

    @Test fun interpretsOnlyExplicitNonBase32Encodings() = runTest {
        val result = read("name,secret,encoding\nBob,Zm8,base64\nCarol,666f,hex\nBad,not@hex,hex\nDave,MY,base32\nEve,MZXW6,unknown")
        assertEquals(listOf("fo", "fo", "f"), result.accounts.map { it.otp.secret.decodeToString() })
        assertEquals(listOf(4, 6), result.issues.map { it.index })
        assertTrue(result.issues.all { it.reason == Issue.KEY })
    }

    @Test fun linksIsolateBadRecordsAndKeepSourceLineNumbers() = runTest {
        val result = read(
            "\uFEFF# Ente\r\n\r\notpauth://totp/First:a?secret=MY&issuer=First\r\n" +
                "otpauth://hotp/b?counter=4&secret=MY\nnot-a-link\n" +
                "otpauth://totp/Example:amy%2Btwo?period=60&algorithm=SHA-256&digits=8&secret=MZXW6&codeDisplay=%7B%7D\n" +
                "otpauth://totp/c?secret=MY&secret=MZXW6\notpauth://totp/d?secret=MY&digits=7",
        )
        assertEquals(AccountFormat.TXT, result.format)
        assertEquals(listOf("a", "amy+two"), result.accounts.map { it.otp.name })
        assertEquals(8, result.accounts.last().otp.digits)
        assertEquals(60, result.accounts.last().otp.period)
        assertEquals(listOf(4, 5, 7, 8), result.issues.map { it.index })
        assertEquals(listOf(Issue.TYPE, Issue.URI, Issue.CONFLICT, Issue.DIGITS), result.issues.map { it.reason })
        val links = AccountFiles.encode(AccountFormat.TXT, result.accounts).decodeToString().lines()
        assertEquals(2, links.size)
        assertTrue(links.all { it.startsWith("otpauth://totp/") })
    }

    @Test fun importedLinksPreserveLiteralPlusesAndRecognizeFormEncodedIssuerSpaces() = runTest {
        val result = read(
            "otpauth://totp/A%20B:user%2Btag?secret=MY&issuer=A+B\n" +
                "otpauth://totp/A%2BB:user?secret=MY&issuer=A%2BB\n" +
                "otpauth://totp/A:user?secret=MY&issuer=Other",
        )
        assertEquals(listOf("A B", "A+B"), result.accounts.map { it.otp.issuer })
        assertEquals("user+tag", result.accounts.first().otp.name)
        assertEquals(listOf(FileIssue(3, Issue.CONFLICT)), result.issues)
    }

    @Test fun rejectsMalformedOrOversizedContainersAndUnrepresentableLabels() = runTest {
        suspend fun rejected(data: ByteArray, reason: Reason) {
            val failure = assertFailsWith<TransferFailure> { AccountFiles.decode(data) }
            assertEquals(reason, failure.reason)
            assertEquals(reason.name, failure.message)
        }
        rejected("name,secret\n".encodeToByteArray() + byteArrayOf(0xff.toByte(), 44, 77, 89), Reason.ACCOUNT_FILE_INVALID)
        rejected("name,secret\n".encodeToByteArray(), Reason.ACCOUNT_FILE_EMPTY)
        rejected(ByteArray(AccountFiles.MAX_BYTES + 1), Reason.FILE_SIZE_LIMIT)
        rejected(("name,secret\n" + "a,MY\n".repeat(AccountCodec.MAX_COUNT + 1)).encodeToByteArray(), Reason.ACCOUNT_FILE_COUNT)
        rejected("AUTHENTICATORPRO".encodeToByteArray() + byteArrayOf(-1), Reason.ACCOUNT_FILE_ENCRYPTED)
        val invalid = Account(Otp("a:b", "test", byteArrayOf(1)))
        for (format in AccountFormat.entries) {
            val failure = assertFailsWith<TransferFailure> { AccountFiles.encode(format, listOf(invalid)) }
            assertEquals(Reason.ACCOUNT_FILE_LABEL, failure.reason)
        }
    }
}
