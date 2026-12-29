package top.yukonga.authix.qr

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.LuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.WriterException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import top.yukonga.authix.transfer.QrMatrix
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason

object QrCodeEncoder {
    fun encode(value: String): QrMatrix {
        val matrix = try {
            QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, 0, 0)
        } catch (_: WriterException) {
            throw TransferFailure(Reason.QR_CAPACITY)
        }
        val size = matrix.width
        return QrMatrix(size, BooleanArray(size * size) { matrix[it % size, it / size] }).also { matrix.clear() }
    }

    fun decode(source: LuminanceSource): String? = try {
        QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text
    } catch (_: ReaderException) {
        null
    }
}
