package top.yukonga.authix.transfer.plain

import kotlinx.coroutines.test.runTest
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.otp.Otp
import top.yukonga.authix.transfer.TransferFailure
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class CsvAccountsTest {
    private suspend fun decode(csv: String) = AccountFiles.decode(AccountFormat.CSV, csv.encodeToByteArray())

    @Test fun readsReorderedHeadersMixedLineEndingsAndQuotedFields() = runTest {
        val accounts = decode(
            "\uFEFF\r\nnotes,\"Key\",account,service,group,extra\r\n" +
                "\"ignored,\r\n\"\"multiline\"\"\",MZXW6YTBOI,\"  用户,\"\"一\"\"  \",服务,,\r" +
                "\n\n,MY,\"'=literal\",,个人,\n" +
                ",MY,第三位,\"\",,",
        )
        assertEquals(listOf("  用户,\"一\"  ", "'=literal", "第三位"), accounts.map { it.otp.name })
        assertEquals(listOf("服务", "", ""), accounts.map { it.otp.issuer })
        assertEquals(listOf("", "个人", ""), accounts.map { it.group })
        assertTrue(accounts.first().otp.secret.contentEquals("foobar".encodeToByteArray()))
        accounts.forEach(Account::clear)
    }

    @Test fun exportsQuotedTextAndPlainOtpParametersWithCrLf() = runTest {
        val otp = Otp("\"服务\",二", "用户,甲", "foobar".encodeToByteArray(), Algorithm.SHA512, 8, 45)
        val account = Account(otp, "\"工作\"")
        val bytes = AccountFiles.encode(AccountFormat.CSV, listOf(account))
        val text = bytes.decodeToString()
        assertTrue(text.contains("\r\n\"\"\"服务\"\",二\",\"用户,甲\",MZXW6YTBOI,SHA512,8,45,\"\"\"工作\"\"\""))
        assertTrue(text.endsWith("\r\n"))
        val restored = AccountFiles.decode(AccountFormat.CSV, bytes).single()
        assertEquals(otp.issuer, restored.otp.issuer)
        assertEquals(otp.name, restored.otp.name)
        assertEquals(account.group, restored.group)
        assertEquals(otp.algorithm, restored.otp.algorithm)
        assertEquals(otp.digits, restored.otp.digits)
        assertEquals(otp.period, restored.otp.period)
        assertTrue(otp.secret.contentEquals(restored.otp.secret))
        restored.clear()
        account.clear()
    }

    @Test fun spreadsheetFormulaProtectionIsReversibleForAllTextColumns() = runTest {
        val labels = listOf("=1+1", "+1", "-2", "@SUM(1)", "  =1", "'", "'=1", "''@name", "＝1", "\uFEFF+2")
        val accounts = labels.map { Account(Otp(it, it, byteArrayOf(102)), it) }
        val bytes = AccountFiles.encode(AccountFormat.CSV, accounts)
        val text = bytes.decodeToString()
        for (label in labels) {
            assertTrue(text.contains("\r\n\"'$label\",\"'$label\",MY,SHA1,6,30,\"'$label\""))
        }
        val restored = AccountFiles.decode(AccountFormat.CSV, bytes)
        assertEquals(labels, restored.map { it.otp.issuer })
        assertEquals(labels, restored.map { it.otp.name })
        assertEquals(labels, restored.map { it.group })
        restored.forEach(Account::clear)
        accounts.forEach(Account::clear)
    }

    @Test fun rejectsMissingOrAmbiguousHeadersAndMalformedRows() = runTest {
        for (csv in listOf(
            "user,MY\nother,MY",
            "name,issuer\nuser,MY",
            "secret,issuer\nMY,user",
            "name,secret,username\nfirst,MY,second",
            "name,secret,secret\nuser,MY,MY",
            "name,secret\nuser,MY\nother",
            "name,secret\nuser,MY,",
            "name,secret\nuser\"oops,MY",
            "name,secret\n\"user\"oops,MY",
            "name,secret\n\"user,MY",
            "name,secret,unused\nuser,MY,\"unterminated\"\"",
            "name,secret\n\"\",MY",
            "name,secret\nuser,",
        )) {
            assertFailsWith<TransferFailure> { decode(csv) }
        }
    }
}
