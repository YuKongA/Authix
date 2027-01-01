package top.yukonga.authix

import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.otp.Otp
import top.yukonga.authix.otp.OtpAuthUri
import top.yukonga.authix.otp.codeAt
import top.yukonga.authix.qr.QrImages
import top.yukonga.authix.transfer.TransferFailure
import java.io.ByteArrayOutputStream

class QrFlowTest {
    @Test fun exportedMatrixScansBackFromImage() = runTest {
        val otp = Otp("服务 A", "测试@example.invalid", byteArrayOf(0, 1, 2, 3, 4, 5), Algorithm.SHA256, 8, 60)
        val matrix = QrImages.encode(OtpAuthUri.encode(otp))
        val side = matrix.side * 6
        val pixels = IntArray(side * side) {
            if (matrix.pixels[(it / side / 6) * matrix.side + it % side / 6]) Color.BLACK else Color.WHITE
        }
        val image = Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888)
        val output = ByteArrayOutputStream()
        image.compress(Bitmap.CompressFormat.PNG, 100, output)
        val scanned = OtpAuthUri.parse(QrImages.image(output.toByteArray()))
        assertEquals(otp.issuer, scanned.issuer)
        assertEquals(otp.name, scanned.name)
        assertArrayEquals(otp.secret, scanned.secret)
        assertEquals(otp.algorithm, scanned.algorithm)
        assertEquals(otp.period, scanned.period)
        assertEquals(otp.digits, scanned.digits)
        for (at in listOf(59_999L, 60_000L)) assertEquals(otp.codeAt(at), scanned.codeAt(at))
        matrix.clear()
        assertFalse(matrix.pixels.any { it })
    }

    @Test fun rejectsInvalidImages() {
        val failure = assertThrows(TransferFailure::class.java) { QrImages.image(byteArrayOf(1, 2, 3)) }
        assertEquals(TransferFailure.Reason.IMAGE_INVALID, failure.reason)
    }
}
