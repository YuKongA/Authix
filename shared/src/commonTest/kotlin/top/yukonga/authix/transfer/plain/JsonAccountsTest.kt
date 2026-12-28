package top.yukonga.authix.transfer.plain

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.otp.Otp
import top.yukonga.authix.transfer.TransferFailure
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull

class JsonAccountsTest {
    private val format = AccountFormat.JSON
    private val valid = """{"name":"first","secret":"MY"}"""

    @Test fun exportsOnlyPortableFieldsAndRoundTripsEscapedTextAndNumbers() = runTest {
        val account = Account(Otp(" 服务 \"一\" ", "a\\b, 研发", "foo".encodeToByteArray(), Algorithm.SHA256, 8, 45), " 组 ")
        val bytes = AccountFiles.encode(format, listOf(account))
        val expected = """[{"issuer":" 服务 \"一\" ","name":"a\\b, 研发","secret":"MZXW6","algorithm":"SHA256","digits":8,"period":45,"group":" 组 "}]"""
        assertEquals(Json.parseToJsonElement(expected), Json.parseToJsonElement(bytes.decodeToString()))

        val imported = AccountFiles.decode(format, bytes).single()
        assertEquals(account.otp.issuer, imported.otp.issuer)
        assertEquals(account.otp.name, imported.otp.name)
        assertContentEquals(account.otp.secret, imported.otp.secret)
        assertEquals(account.otp.algorithm, imported.otp.algorithm)
        assertEquals(account.otp.digits, imported.otp.digits)
        assertEquals(account.otp.period, imported.otp.period)
        assertEquals(account.group, imported.group)
    }

    @Test fun readsWrappedRowsInOrderWithAliasesNumericStringsAndMissingOptions() = runTest {
        val accounts = decode("""
            {"version":1,"accounts":[
                {"Service":"公司","LABEL":"\u5f20\u4e09","key":"MZXW6","algo":"SHA512","digits":"8","interval":"60","favorite":true},
                {"username":"second","secret":"MY","algorithm":"","digits":null,"group":null},
                $valid
            ]}
        """)
        assertEquals(listOf("张三", "second", "first"), accounts.map { it.otp.name })
        val first = accounts.first().otp
        assertEquals("公司", first.issuer)
        assertContentEquals("foo".encodeToByteArray(), first.secret)
        assertEquals(Algorithm.SHA512, first.algorithm)
        assertEquals(8, first.digits)
        assertEquals(60, first.period)
        for (account in accounts.drop(1)) {
            assertEquals("", account.otp.issuer)
            assertEquals("", account.group)
            assertEquals(Algorithm.SHA1, account.otp.algorithm)
            assertEquals(6, account.otp.digits)
            assertEquals(30, account.otp.period)
        }
    }

    @Test fun rejectsMalformedDocumentsWithoutExposingTheInput() = runTest {
        for (text in listOf(
            "null", valid, "[]", "{}", """{"accounts":$valid}""", "[$valid,]", "[$valid] trailing",
            """[{"name":"private-label","secret":"MY"""", """[{"name":"private-label","secret":MY}]""",
            """[{"name":"private-label","secret":"MY","other":unquoted}]""",
        )) {
            val failure = assertFailsWith<TransferFailure> { decode(text) }
            assertNull(failure.cause)
            assertFalse(failure.message.orEmpty().contains("private-label"))
        }
    }

    @Test fun neverSilentlyReplacesDuplicateFieldsOrArrays() = runTest {
        for (text in listOf(
            """[{"name":"first","name":"last","secret":"MY"}]""",
            """[{"name":"first","\u006eame":"last","secret":"MY"}]""",
            """[{"name":"first","secret":"MY","KEY":"MZXW6"}]""",
            """[{"name":"first","secret":"MY","period":null,"interval":60}]""",
            """{"accounts":[$valid],"accounts":[$valid]}""",
        )) assertFailsWith<TransferFailure> { decode(text) }
    }

    @Test fun rejectsEntireArrayWhenOneRowIsIncompleteOrAmbiguous() = runTest {
        for (row in listOf(
            "null", "[]", "{}", """{"secret":"MY"}""", """{"name":"x","secret":null}""",
            """{"name":1,"secret":"MY"}""", """{"name":"x","secret":22}""",
            """{"name":"x","secret":"MY","issuer":true}""", """{"name":"x","secret":"MY","group":{}}""",
            """{"name":"x","secret":"MY","digits":06}""", """{"name":"x","secret":"MY","period":3.5}""",
            """{"name":"\uD800","secret":"MY"}""", """{"name":"x","secret":"MY","digits":[8]}""",
        )) assertFailsWith<TransferFailure> { decode("[$valid,$row]") }
    }

    private suspend fun decode(text: String) = AccountFiles.decode(format, text.encodeToByteArray())
}
