package top.yukonga.authix.transfer.plain

import kotlinx.coroutines.test.runTest
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.otp.Otp
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.plain.FileIssue.Reason
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class CsvAccountsTest {
    private val bitwarden = "folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp"
    private val android = "folder,favorite,type,name,login_uri,login_totp"

    private suspend fun decode(csv: String) = AccountFiles.decode(csv.encodeToByteArray())

    @Test fun readsReorderedHeadersMixedLineEndingsAndQuotedFields() = runTest {
        val result = decode(
            "\uFEFF\r\nnotes,\"Key\",account,service,group,extra\r\n" +
                "\"ignored,\r\n\"\"multiline\"\"\",MZXW6YTBOI,\"  用户,\"\"一\"\"  \",服务,,\r" +
                "\n\n,MY,\"'=literal\",,个人,\n" +
                ",MY,第三位,\"\",,",
        )
        val accounts = result.accounts
        assertEquals(AccountFormat.CSV, result.format)
        assertEquals(listOf("  用户,\"一\"  ", "'=literal", "第三位"), accounts.map { it.otp.name })
        assertEquals(listOf("服务", "", ""), accounts.map { it.otp.issuer })
        assertEquals(listOf("", "个人", ""), accounts.map { it.group })
        assertContentEquals("foobar".encodeToByteArray(), accounts.first().otp.secret)
        accounts.forEach(Account::clear)
    }

    @Test fun readsBitwardenAndroidShortAndExtendedRowsIncludingUnquotedCommas() = runTest {
        val uri = "otpauth://totp/A%2C%20B%3Abob?secret=MY&algorithm=SHA256&digits=8&period=45&issuer=A%2C%20B"
        val result = decode(
            "$android\n" +
                ",,1,Work,,otpauth://totp/Work%3Aalice?secret=MY&issuer=Work,Work,30,6\n" +
                ",,1,A, B,,$uri,A, B,45,8\n" +
                ",,1,Work,,otpauth://totp/Work%3Abad?secret=MY,Other,30,6\n" +
                ",,1,A, B,,$uri,A, B,30,8\n" +
                ",,1,Work,,otpauth://totp/Work%3Abad?secret=MY,Work,not-a-period,6\n" +
                "Home,,login,Example,,otpauth://totp/Example:carol?secret=MY",
        )
        assertEquals(listOf("alice", "bob", "carol"), result.accounts.map { it.otp.name })
        val second = result.accounts[1].otp
        assertEquals("A, B", second.issuer)
        assertEquals(Algorithm.SHA256, second.algorithm)
        assertEquals(45, second.period)
        assertEquals(8, second.digits)
        assertEquals("Home", result.accounts.last().group)
        assertEquals(listOf(4, 5, 6), result.issues.map { it.index })
        assertEquals(listOf(Reason.CONFLICT, Reason.CONFLICT, Reason.COLUMNS), result.issues.map { it.reason })
        result.accounts.forEach(Account::clear)
    }

    @Test fun androidExporterRepeatsUnquotedIssuerEvenWhenItContainsDoubleQuotes() = runTest {
        val service = "Team \"A\", Inc"
        val uri = "otpauth://totp/Team%20%26quot%3BA%26quot%3B%2C%20Inc%3Aalice?secret=MY&issuer=Team%20%22A%22%2C%20Inc"
        val record = decode("$android\n,,1,$service,,$uri,$service,30,6").accounts.single()
        assertEquals(service, record.otp.issuer)
        assertEquals("alice", record.otp.name)
    }

    @Test fun importsBitwardenVaultTotpsWithoutPasswordsNotesOrWebsites() = runTest {
        val result = decode(
            "$bitwarden\r\n" +
                ",,login,Example,,,0,,alice,,otpauth://totp/Example:alice?secret=MY&issuer=Example\r\n" +
                "Work,1,1,Office,\"ignore,me\",,0,https://example.invalid,bob,MY,MZXW6YTBOI\r\n" +
                ",,login,Ignored,MY,,0,https://example.invalid,nobody,MZXW6YTBOI,\r\n" +
                ",,note,Ignored,MY,,0,,,,\r\n" +
                ",,login,Another,,,0,,user,MY,bad!\r\n" +
                ",,login,Home,,,0,otpauth://totp/Home:carol?secret=MY,,,\r\n" +
                ",,login,Only title,,,0,,,MY,MY",
        )
        assertEquals(3, result.skipped)
        assertEquals(6, result.issues.single().index)
        assertEquals(listOf("alice", "bob", "Only title"), result.accounts.map { it.otp.name })
        assertEquals("Office", result.accounts[1].otp.issuer)
        assertEquals("Work", result.accounts[1].group)
        assertContentEquals("foobar".encodeToByteArray(), result.accounts[1].otp.secret)
        result.accounts.forEach(Account::clear)
    }

    @Test fun bitwardenReadsOnlyDedicatedTotpValuesOnLoginItems() = runTest {
        val website = "otpauth://totp/NotAnAccount?secret=MY"
        for (csv in listOf(
            "$android\n,,1,Missing,$website,\n,,2,Note,,MY\n,,1,Valid,$website,MZXW6",
            "$bitwarden\n,,login,Missing,,,0,$website,,,\n,,note,Note,,,0,,,,MY\n,,login,Valid,,,0,$website,,,MZXW6",
        )) {
            val result = decode(csv)
            assertEquals(1, result.skipped)
            assertEquals(listOf(FileIssue(3, Reason.TYPE)), result.issues)
            val account = result.accounts.single()
            assertEquals("Valid", account.otp.name)
            assertContentEquals("foo".encodeToByteArray(), account.otp.secret)
            account.clear()
        }
    }

    @Test fun readsOnly1PasswordOtpColumnsAndSkipsLoginsWithoutOtp() = runTest {
        for (otpHeader in listOf("One-time password", "OTPAuth")) {
            val result = decode(
                "Title,URL,Username,Password,$otpHeader,Favorite,Archived,Tags,Notes\n" +
                    "Site,https://example.invalid,alice,MY,MZXW6YTBOI,false,false,,MY\n" +
                    "Ignored,https://example.invalid,bob,MY,,false,false,,MY\n" +
                    "Label,https://example.invalid,carol,MY,otpauth://totp/Real:token?secret=MY,false,false,,",
            )
            assertEquals(1, result.skipped)
            assertTrue(result.issues.isEmpty())
            assertEquals(listOf("Site", "Real"), result.accounts.map { it.otp.issuer })
            assertEquals(listOf("alice", "token"), result.accounts.map { it.otp.name })
            assertContentEquals("foobar".encodeToByteArray(), result.accounts.first().otp.secret)
            result.accounts.forEach(Account::clear)
        }
    }

    @Test fun detectsSeparatorsAndHeaderlessOtpRecords() = runTest {
        for (csv in listOf(
            "sep=;\r\nprovider;accountName;key;algo;digits;interval;category\r\n\"A, B\";bob;MY;SHA512;8;45;Work",
            "\"A, B\"\tbob\tMY\tSHA512\t8\t45\tWork",
            "\"A, B\";bob;MY;SHA512;8;45;Work",
        )) {
            val account = decode(csv).accounts.single()
            assertEquals("A, B", account.otp.issuer)
            assertEquals("bob", account.otp.name)
            assertEquals(Algorithm.SHA512, account.otp.algorithm)
            assertEquals(8, account.otp.digits)
            assertEquals(45, account.otp.period)
            assertEquals("Work", account.group)
            account.clear()
        }
        val simple = decode("alice,MY\nbob,MZXW6YTBOI")
        assertEquals(listOf("alice", "bob"), simple.accounts.map { it.otp.name })
        simple.accounts.forEach(Account::clear)
        val triple = decode("Work,alice,MY").accounts.single()
        assertEquals("Work", triple.otp.issuer)
        assertEquals("alice", triple.otp.name)
        triple.clear()
    }

    @Test fun reportsPhysicalLineNumbersAndResumesAfterBadRows() = runTest {
        val result = decode(
            "sep=;\r\n\r\nname;secret;notes\n" +
                "first;MY;\"long\r\nnotes\"\r\n" +
                "short;MY\rwide;MY;;extra\nmissing;;\ninvalid;bad!;\nlast;MY;",
        )
        assertEquals(listOf("first", "last"), result.accounts.map { it.otp.name })
        assertEquals(listOf(6, 7, 8, 9), result.issues.map { it.index })
        assertEquals(listOf(Reason.COLUMNS, Reason.COLUMNS, Reason.MISSING_KEY, Reason.KEY), result.issues.map { it.reason })
        result.accounts.forEach(Account::clear)

        val bad = decode("name,secret\n\"\",MY\nother,\n")
        assertTrue(bad.accounts.isEmpty())
        assertEquals(listOf(Reason.MISSING_NAME, Reason.MISSING_KEY), bad.issues.map { it.reason })
        assertEquals(0, bad.skipped)
    }

    @Test fun skipsWideAndLongUnrelatedFieldsWithoutLosingLaterRecords() = runTest {
        val padding = ",".repeat(4096)
        val large = "x".repeat(64 * 1024)
        val result = decode(
            "name,notes${padding}secret\n" +
                "first,\"$large\r\n\"\"quoted\"\"\"${padding}MY\n" +
                "invalid,${padding}$large\n" +
                "last,${padding}MY",
        )
        assertEquals(listOf("first", "last"), result.accounts.map { it.otp.name })
        assertEquals(4, result.issues.single().index)
        result.accounts.forEach(Account::clear)
    }

    @Test fun exportsBitwardenColumnsWithQuotedTextAndPortableUri() = runTest {
        val otp = Otp("\"服务\",二", "用户,甲", "foobar".encodeToByteArray(), Algorithm.SHA512, 8, 45)
        val account = Account(otp, "\"工作\"")
        val bytes = AccountFiles.encode(AccountFormat.CSV, listOf(account))
        val text = bytes.decodeToString()
        assertTrue(text.startsWith("$bitwarden\r\n\"\"\"工作\"\"\",,login,\"\"\"服务\"\",二\",,,0,,\"用户,甲\",,otpauth://totp/"))
        assertTrue(text.contains("secret=MZXW6YTBOI"))
        assertTrue(text.endsWith("\r\n"))
        val restored = AccountFiles.decode(bytes).accounts.single()
        assertEquals(otp.issuer, restored.otp.issuer)
        assertEquals(otp.name, restored.otp.name)
        assertEquals(account.group, restored.group)
        assertEquals(otp.algorithm, restored.otp.algorithm)
        assertEquals(otp.digits, restored.otp.digits)
        assertEquals(otp.period, restored.otp.period)
        assertContentEquals(otp.secret, restored.otp.secret)
        restored.clear()
        account.clear()
    }

    @Test fun spreadsheetFormulaProtectionIsReversibleForAllTextColumns() = runTest {
        val labels = listOf("=1+1", "+1", "-2", "@SUM(1)", "  =1", "'", "'=1", "''@name", "＝1", "\uFEFF+2", "'\u200B=1")
        val accounts = labels.map { Account(Otp(it, it, byteArrayOf(102)), it) }
        val bytes = AccountFiles.encode(AccountFormat.CSV, accounts)
        val text = bytes.decodeToString()
        for (line in text.trimEnd().split("\r\n").drop(1)) {
            assertTrue(line.startsWith("\"'"))
            assertTrue(line.contains(",,login,\"'"))
            assertTrue(line.contains(",,,0,,\"'"))
        }
        val restored = AccountFiles.decode(bytes).accounts
        assertEquals(labels, restored.map { it.otp.issuer })
        assertEquals(labels, restored.map { it.otp.name })
        assertEquals(labels, restored.map { it.group })
        restored.forEach(Account::clear)
        accounts.forEach(Account::clear)
    }

    @Test fun rejectsAmbiguousHeadersNonOtpPasswordsAndStructurallyBrokenFiles() = runTest {
        for (csv in listOf(
            "username,password\nalice,MY",
            "Title,URL,Username,Password\nExample,https://example.invalid,alice,MY",
            "bob,ordinary-password\nalice,MY",
            "name,issuer\nuser,MY",
            "name,secret,username\nfirst,MY,second",
            "name,secret,secret\nuser,MY,MY",
            "name,secret\nuser\"oops,MY",
            "name,secret\n\"user\"oops,MY",
            "name,secret\n\"user,MY",
            "name,secret,unused\nok,MY,\nuser,MY,\"unterminated\"\"",
        )) {
            assertFailsWith<TransferFailure> { decode(csv) }
        }
    }
}
