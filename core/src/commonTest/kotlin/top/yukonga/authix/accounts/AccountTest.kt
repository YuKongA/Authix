package top.yukonga.authix.accounts

import kotlinx.coroutines.test.runTest
import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.otp.Otp
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AccountTest {
    private val first = Account(Otp("Service", "User", byteArrayOf(0, 1)), "个人")
    private val other = Account(Otp("Service", "User", byteArrayOf(2, 3), Algorithm.SHA512, 8, 60), "工作")

    @Test fun editingOneOfTwoNamesKeepsTheRightSecretAndPosition() {
        val edited = Account.manual(first, "Service", "Alice", "", "新分组", Algorithm.SHA256, 8, "45")
        first.clear()
        val records = AccountCodec.decode(AccountCodec.encode(listOf(edited, other).move(0, 1)))
        assertEquals(listOf(other.id, first.id), records.map { it.id })
        assertTrue(records[1].matches("alice", "新分组"))
        assertFalse(records[0].matches("service", "新分组"))
        assertTrue(records[0].matches("seR", null))
        assertContentEquals(byteArrayOf(0, 1), records[1].otp.secret)
        assertEquals(Algorithm.SHA256, records[1].otp.algorithm)
        assertEquals(8, records[1].otp.digits)
        assertEquals(45, records[1].otp.period)
        assertEquals(Algorithm.SHA512, records[0].otp.algorithm)
        assertEquals(60, records[0].otp.period)
        val remaining = AccountCodec.decode(AccountCodec.encode(records - records[1]))
        assertEquals(other.id, remaining.single().id)
        assertContentEquals(byteArrayOf(2, 3), remaining.single().otp.secret)
    }

    @Test fun rejectsMalformedAccountPayloads() {
        val data = AccountCodec.encode(listOf(first))
        for (stop in 0 until data.size) assertFailsWith<InvalidAccounts> { AccountCodec.decode(data.copyOf(stop)) }
        assertFailsWith<InvalidAccounts> { AccountCodec.decode(data + 0) }
        assertFailsWith<InvalidAccounts> { AccountCodec.decode(data.copyOf().apply { this[4] = 127 }) }
        assertFailsWith<InvalidAccounts> { AccountCodec.decode(data.copyOf().apply { this[24] = -1 }) }
        assertFailsWith<InvalidAccounts> { AccountCodec.decode(AccountCodec.encode(listOf(first, first))) }
        assertFailsWith<IllegalArgumentException> { Account.manual(null, "", "Sample", "INVALID!", "", Algorithm.SHA1, 6, "30") }
    }

    @Test fun copyChecksTheClockAgainAfterComputing() = runTest {
        val item = Account(Otp("", "RFC", "12345678901234567890".encodeToByteArray()))
        val samples = listOf(29_999L, 30_000L, 30_002L).iterator()
        assertEquals("287082", item.currentCode { samples.next() })
    }
}
