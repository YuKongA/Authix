package top.yukonga.authix.otp

import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.otp.InputFailure.Reason
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class OtpAuthUriTest {
    private val prefix = "otpauth://totp/"
    private val sample = "${prefix}Example:alice@google.com?secret=JBSWY3DPEHPK3PXP&issuer=Example"

    @Test fun keyUriExample() {
        val otp = OtpAuthUri.parse(sample)
        assertEquals("Example", otp.issuer)
        assertEquals("alice@google.com", otp.name)
        assertContentEquals("48656c6c6f21deadbeef".hexToByteArray(), otp.secret)
        assertEquals(Algorithm.SHA1, otp.algorithm)
        assertEquals(6, otp.digits)
        assertEquals(30, otp.period)
    }

    @Test fun unicodeAndReservedCharactersRoundTripWithNonDefaultParameters() {
        val service = "%E6%9C%8D%E5%8A%A1%26A"
        val account = "%E6%B5%8B%E8%AF%95%2B%2F%3D%3F%23%25"
        val otp = OtpAuthUri.parse(
            "$prefix$service%3a%20$account?issuer=$service&secret=aaap6%3D%3D%3D&digits=8&algorithm=SHA512&period=60",
        )
        assertEquals("服务&A", otp.issuer)
        assertEquals("测试+/=?#%", otp.name)
        assertContentEquals(byteArrayOf(0, 0, -1), otp.secret)
        assertEquals(Algorithm.SHA512, otp.algorithm)
        assertEquals(8, otp.digits)
        assertEquals(60, otp.period)
        assertEquals(
            "$prefix$service:$account?secret=AAAP6&issuer=$service&algorithm=SHA512&digits=8&period=60",
            OtpAuthUri.encode(otp),
        )
        roundTrip(otp)
    }

    @Test fun issuerCanBeOmittedOrAppearInEitherLocation() {
        val bare = OtpAuthUri.parse("${prefix}a+b?secret=MY")
        assertEquals("", bare.issuer)
        assertEquals("a+b", bare.name)
        roundTrip(bare)
        assertEquals("A+B", OtpAuthUri.parse("${prefix}A+B:a?secret=MY").issuer)
        val queryOnly = OtpAuthUri.parse("${prefix}a?secret=MY&issuer=A+B&algorithm=SHA256&image=example")
        assertEquals("A+B", queryOnly.issuer)
        assertEquals(Algorithm.SHA256, queryOnly.algorithm)
        roundTrip(queryOnly)
        roundTrip(Otp("服务", " 账户", byteArrayOf(0)))
    }

    @Test fun maximumFieldsRoundTrip() {
        roundTrip(Otp("服".repeat(512), "名".repeat(512), ByteArray(1024) { it.toByte() }, period = Int.MAX_VALUE))
    }

    private fun roundTrip(otp: Otp) {
        val parsed = OtpAuthUri.parse(OtpAuthUri.encode(otp))
        assertEquals(otp.issuer, parsed.issuer)
        assertEquals(otp.name, parsed.name)
        assertContentEquals(otp.secret, parsed.secret)
        assertEquals(otp.algorithm, parsed.algorithm)
        assertEquals(otp.digits, parsed.digits)
        assertEquals(otp.period, parsed.period)
    }

    @Test fun rejectsAmbiguousLabelsAndUnsupportedTypes() {
        for (uri in listOf(
            "otpauth://hotp/a?secret=MY&counter=1", "https://totp/a?secret=MY", "otpauth://totp@host/a?secret=MY",
            "${prefix}a?secret=MY&counter=0", "${prefix}a?secret=MY#fragment", "${prefix}a/b?secret=MY",
            "${prefix}a:b?secret=MY&issuer=c", "${prefix}a:b%3Ac?secret=MY", "${prefix}a?secret=MY&issuer=b%3Ac",
            "$prefix:a?secret=MY", "${prefix}a:%20?secret=MY", "${prefix}a%00b?secret=MY",
            "${prefix}a?issuer=x", "${prefix}a?secret=", "${prefix}a?secret=MY&digits", "${prefix}a?secret=MY&",
        )) {
            assertFailsWith<InputFailure> { OtpAuthUri.parse(uri) }
        }
        for (otp in listOf(Otp("a:b", "c", byteArrayOf(1)), Otp("a", "b:c", byteArrayOf(1)))) {
            assertFailsWith<InputFailure> { OtpAuthUri.encode(otp) }
        }
    }

    @Test fun rejectsDuplicateAndInvalidParametersInsteadOfDefaulting() {
        for (params in listOf(
            "s%65cret=MY", "ISSUER=Example", "algorithm=SHA1&algorithm=SHA1", "digits=6&Digits=8", "period=30&period=60",
            "digits=7", "digits=", "digits=06", "period=0", "period=-1", "period=+1", "period=1.5", "period=",
            "period=2147483648", "algorithm=", "algorithm=MD5",
        )) {
            assertFailsWith<InputFailure> { OtpAuthUri.parse("$sample&$params") }
        }
    }

    @Test fun malformedInputReportsOnlySanitizedReasons() {
        fun reason(uri: String): Reason {
            val failure = assertFailsWith<InputFailure> { OtpAuthUri.parse(uri) }
            assertEquals(failure.reason.name, failure.message)
            return failure.reason
        }
        assertEquals(Reason.INVALID_BASE32, reason("${prefix}a?secret=JBSWY3DPEHPK3PX1"))
        assertEquals(Reason.UNSUPPORTED_ALGORITHM, reason("$sample&algorithm=invalid"))
        for (uri in listOf(
            "${prefix}a%?secret=MY",
            "$prefix%f?secret=MY",
            "$prefix%FF?secret=MY",
            "$prefix%C0%80?secret=MY",
            "$prefix%ED%A0%80?secret=MY",
            "${prefix}a?secret=MY%xy",
            "$sample&%G0=x",
            "$sample&extra=%a1",
        )) {
            assertEquals(Reason.INVALID_LINK_ENCODING, reason(uri))
        }
    }

    @Test fun base32Rfc4648Vectors() {
        for ((plain, padded) in listOf(
            "f" to "MY======",
            "fo" to "MZXQ====",
            "foo" to "MZXW6===",
            "foob" to "MZXW6YQ=",
            "fooba" to "MZXW6YTB",
            "foobar" to "MZXW6YTBOI======",
        )) {
            val bytes = plain.encodeToByteArray()
            val unpadded = padded.trimEnd('=')
            assertContentEquals(bytes, Base32.decode(padded))
            assertContentEquals(bytes, Base32.decode(unpadded.lowercase()))
            assertEquals(unpadded, Base32.encode(bytes))
        }
    }

    @Test fun rejectsNonCanonicalLengthsPaddingTrailingBitsAndAlphabet() {
        for (value in listOf(
            "", "=", "A", "AAA", "AAAAAA", "MY=", "MY=======", "MY=====A", "M=Y=====", "MZ", "MZ======",
            "MZXr", "MZXW7", "MZXW6YR", "M0", "M1", "M8", "M9", "M-", "M ", "M\n", "ıA", "A".repeat(1640),
        )) {
            assertFailsWith<InputFailure> { Base32.decode(value) }
        }
    }
}
