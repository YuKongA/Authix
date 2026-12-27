package top.yukonga.authix.otp

import kotlinx.coroutines.test.runTest
import top.yukonga.authix.crypto.Algorithm
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Instant

class TotpTest {
    private val secret = "12345678901234567890".encodeToByteArray()

    @Test fun rfc6238AppendixB() = runTest {
        val seed = "1234567890".repeat(7)
        val sha1 = Otp("", "RFC", secret, Algorithm.SHA1, 8)
        val sha256 = Otp("", "RFC", seed.take(32).encodeToByteArray(), Algorithm.SHA256, 8)
        val sha512 = Otp("", "RFC", seed.take(64).encodeToByteArray(), Algorithm.SHA512, 8)
        suspend fun vector(seconds: Long, first: String, second: String, third: String) {
            assertEquals(first, sha1.codeAt(seconds * 1000))
            assertEquals(second, sha256.codeAt(seconds * 1000))
            assertEquals(third, sha512.codeAt(seconds * 1000))
        }
        vector(59, "94287082", "46119246", "90693936")
        vector(1_111_111_109, "07081804", "68084774", "25091201")
        vector(1_111_111_111, "14050471", "67062674", "99943326")
        vector(1_234_567_890, "89005924", "91819424", "93441116")
        vector(2_000_000_000, "69279037", "90698825", "38618901")
        vector(20_000_000_000, "65353130", "77737706", "47863826")
    }

    @Test fun changesAtExactBoundaryAndFollowsClockRollback() = runTest {
        val otp = Otp("", "RFC", secret)
        assertEquals("755224", otp.codeAt(29_999))
        assertEquals(1, otp.remainingSeconds(29_999))
        assertEquals("287082", otp.codeAt(30_000))
        assertEquals(30, otp.remainingSeconds(30_000))
        assertEquals("755224", otp.codeAt(2_950))
        assertEquals(28, otp.remainingSeconds(2_950))
        assertFailsWith<IllegalArgumentException> { otp.codeAt(-1) }
        assertFailsWith<IllegalArgumentException> { otp.remainingSeconds(-1) }
    }

    @Test fun sameInstantAcrossTimeZonesPreservesLeadingZeros() = runTest {
        val otp = Otp("", "RFC", secret)
        for (timestamp in listOf("2009-02-13T23:31:30Z", "2009-02-14T07:31:30+08:00")) {
            assertEquals("005924", otp.codeAt(Instant.parse(timestamp).toEpochMilliseconds()))
        }
    }

    @Test fun customPeriodsAndCountersBeyond32Bits() = runTest {
        val minute = Otp("", "RFC", secret, period = 60)
        assertEquals("755224", minute.codeAt(59_999))
        assertEquals(1, minute.remainingSeconds(59_999))
        assertEquals("287082", minute.codeAt(60_000))
        assertEquals(60, minute.remainingSeconds(60_000))
        val fast = Otp("", "RFC", secret, period = 1)
        assertEquals("999456", fast.codeAt(4_294_967_296_000))
        assertEquals("108930", fast.codeAt(4_294_967_297_000))
        val slow = Otp("", "RFC", secret, period = Int.MAX_VALUE)
        assertEquals("287082", slow.codeAt(Int.MAX_VALUE * 1000L))
        assertEquals(Int.MAX_VALUE, slow.remainingSeconds(Int.MAX_VALUE * 1000L))
    }

    @Test fun manualEntryRejectsInvalidFieldsAndRedactsAccount() {
        assertFailsWith<IllegalArgumentException> { Otp("", "  ", secret) }
        assertFailsWith<IllegalArgumentException> { Otp("", "a\n", secret) }
        assertFailsWith<IllegalArgumentException> { Otp("\u0085", "a", secret) }
        assertFailsWith<IllegalArgumentException> { Otp("x".repeat(513), "a", secret) }
        assertFailsWith<IllegalArgumentException> { Otp("", "x".repeat(513), secret) }
        assertFailsWith<IllegalArgumentException> { Otp("", "a", byteArrayOf()) }
        assertFailsWith<IllegalArgumentException> { Otp("", "a", ByteArray(1025)) }
        assertFailsWith<IllegalArgumentException> { Otp("", "a", secret, digits = 7) }
        assertFailsWith<IllegalArgumentException> { Otp("", "a", secret, period = 0) }
        assertEquals("Otp", Otp("公司:服务", "测试:账户", secret).toString())
    }
}
