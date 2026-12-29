package top.yukonga.authix.qr

import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class QrEncoderTest {
    @Test fun encodesSmallAndLargePayloadsWithQuietZoneAndFinderPatterns() {
        val small = QrEncoder.encode("otpauth://totp/Example:alice?secret=JBSWY3DPEHPK3PXP&issuer=Example")
        // Minimum side for Version 1 is 21 + 8 = 29; this URI fits in Version 4..5.
        assertTrue(small.side >= 29)
        assertEquals(small.side * small.side, small.pixels.size)
        // Verify 4-module quiet zone on all edges.
        for (i in 0 until small.side) {
            for (border in 0 until 4) {
                assertFalse(small.pixels[border * small.side + i])
                assertFalse(small.pixels[(small.side - 1 - border) * small.side + i])
                assertFalse(small.pixels[i * small.side + border])
                assertFalse(small.pixels[i * small.side + (small.side - 1 - border)])
            }
        }
        // Verify top-left finder center (4+3, 4+3) is dark.
        assertTrue(small.pixels[7 * small.side + 7])

        // Version 7+ exercises version information bits and multi-block alignment patterns.
        val medium = QrEncoder.encode("otpauth://totp/Service:${"a".repeat(200)}?secret=JBSWY3DPEHPK3PXP")
        assertTrue(medium.side >= 45 + 8)

        small.clear()
        assertFalse(small.pixels.any { it })
    }

    @Test fun rejectsPayloadsBeyondQrVersion40Capacity() {
        val failure = assertFailsWith<TransferFailure> {
            QrEncoder.encode("A".repeat(3000))
        }
        assertEquals(Reason.QR_CAPACITY, failure.reason)
    }
}
