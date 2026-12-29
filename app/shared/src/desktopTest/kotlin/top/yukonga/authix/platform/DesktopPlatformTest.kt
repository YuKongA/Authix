package top.yukonga.authix.platform

import kotlinx.coroutines.test.runTest
import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.otp.Otp
import top.yukonga.authix.otp.OtpAuthUri
import top.yukonga.authix.storage.AtomicVaultFile
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.ui.Appearance
import top.yukonga.authix.vault.Protection
import top.yukonga.authix.vault.VaultAccess
import top.yukonga.authix.vault.VaultStore
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopPlatformTest {
    @Test fun desktopQrEncodeAndImageDecodeRoundTrips() {
        val otp = Otp("Authix", "desktop@example.invalid", byteArrayOf(1, 2, 3, 4, 5), Algorithm.SHA256, 8, 60)
        val matrix = DesktopQrImages.encode(OtpAuthUri.encode(otp))
        val scale = 6
        val side = matrix.side * scale
        val image = BufferedImage(side, side, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until matrix.side) {
            for (x in 0 until matrix.side) {
                val rgb = if (matrix.pixels[y * matrix.side + x]) Color.BLACK.rgb else Color.WHITE.rgb
                for (dy in 0 until scale) {
                    for (dx in 0 until scale) {
                        image.setRGB(x * scale + dx, y * scale + dy, rgb)
                    }
                }
            }
        }
        val output = ByteArrayOutputStream()
        assertTrue(ImageIO.write(image, "png", output))
        val decoded = OtpAuthUri.parse(DesktopQrImages.image(output.toByteArray()))
        assertEquals(otp.issuer, decoded.issuer)
        assertEquals(otp.name, decoded.name)
        assertContentEquals(otp.secret, decoded.secret)
        assertEquals(otp.algorithm, decoded.algorithm)
        assertEquals(otp.digits, decoded.digits)
        assertEquals(otp.period, decoded.period)
        matrix.clear()
        assertFalse(matrix.pixels.any { it })
    }

    @Test fun pureKotlinQrEncoderRoundTripsAcrossVersionsViaZxing() {
        val payloads = listOf(
            "Hi", // Version 1 (small, no alignment patterns)
            "otpauth://totp/Example:user@example.com?secret=JBSWY3DPEHPK3PXP&issuer=Example", // Version 4-5
            "otpauth://totp/LongService:${"u".repeat(180)}?secret=JBSWY3DPEHPK3PXP&algorithm=SHA512&digits=8&period=60", // Version 7+ (version info + multi-block)
            "otpauth://totp/Large:${"x".repeat(450)}?secret=JBSWY3DPEHPK3PXP", // Version 10+ (16-bit byte length + multi-block)
        )
        for (payload in payloads) {
            val matrix = DesktopQrImages.encode(payload)
            val scale = 4
            val side = matrix.side * scale
            val image = BufferedImage(side, side, BufferedImage.TYPE_INT_RGB)
            for (y in 0 until matrix.side) {
                for (x in 0 until matrix.side) {
                    val rgb = if (matrix.pixels[y * matrix.side + x]) Color.BLACK.rgb else Color.WHITE.rgb
                    for (dy in 0 until scale) {
                        for (dx in 0 until scale) {
                            image.setRGB(x * scale + dx, y * scale + dy, rgb)
                        }
                    }
                }
            }
            val output = ByteArrayOutputStream()
            assertTrue(ImageIO.write(image, "png", output))
            assertEquals(payload, DesktopQrImages.image(output.toByteArray()))
        }
    }

    @Test fun desktopQrRejectsInvalidImageBytes() {
        val failure = assertFailsWith<TransferFailure> { DesktopQrImages.image(byteArrayOf(1, 2, 3)) }
        assertEquals(TransferFailure.Reason.IMAGE_INVALID, failure.reason)
    }

    @Test fun desktopPreferencesPersistAcrossInstances() {
        val dir = Files.createTempDirectory("authix-prefs-test").toFile()
        try {
            val first = DesktopPreferences(dir)
            assertTrue(first.tapToCopy)
            first.appearance = Appearance.DARK
            first.blur = false
            first.smoothCorners = false
            first.showNextCode = true
            first.tapToCopy = false
            first.lockDelay = 30_000L

            val second = DesktopPreferences(dir)
            assertEquals(Appearance.DARK, second.appearance)
            assertFalse(second.blur)
            assertFalse(second.smoothCorners)
            assertTrue(second.showNextCode)
            assertFalse(second.tapToCopy)
            assertEquals(30_000L, second.lockDelay)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun desktopAutomaticKeyRoundTripsWithVaultStore() = runTest {
        val dir = Files.createTempDirectory("authix-autokey-test").toFile()
        try {
            val payload = "desktop-auto-vault".encodeToByteArray()
            val store = VaultStore(AtomicVaultFile(dir))
            val autoKey = DesktopAutomaticKey(dir)
            store.create(VaultAccess.Automatic(autoKey), payload)
            store.lock()

            val reopened = VaultStore(AtomicVaultFile(dir))
            assertEquals(Protection.AUTOMATIC, reopened.protection())
            assertContentEquals(payload, reopened.unlock(VaultAccess.Automatic(DesktopAutomaticKey(dir))))
        } finally {
            dir.deleteRecursively()
        }
    }
}
