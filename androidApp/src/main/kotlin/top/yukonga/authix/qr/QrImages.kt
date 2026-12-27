package top.yukonga.authix.qr

import android.graphics.BitmapFactory
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.LuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.WriterException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import top.yukonga.authix.transfer.QrMatrix
import top.yukonga.authix.transfer.TransferFailure

internal object QrImages {
    fun encode(value: String): QrMatrix {
        val matrix = try {
            QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, 0, 0)
        } catch (_: WriterException) {
            throw TransferFailure("此账户无法完整放入二维码，请改用加密备份。")
        }
        val size = matrix.width
        return QrMatrix(size, BooleanArray(size * size) { matrix[it % size, it / size] }).also { matrix.clear() }
    }

    fun decode(source: LuminanceSource): String? = try {
        QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text
    } catch (_: ReaderException) {
        null
    }

    fun image(data: ByteArray): String {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, options)
        if (options.outWidth !in 1..16384 || options.outHeight !in 1..16384) {
            throw TransferFailure("图片无效或尺寸过大，请选择一张二维码图片。")
        }
        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 2048) {
            options.inSampleSize *= 2
        }
        val bitmap = BitmapFactory.decodeByteArray(data, 0, data.size, options) ?: throw TransferFailure("无法读取图片。")
        val pixels = IntArray(bitmap.width * bitmap.height)
        try {
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            return decode(RGBLuminanceSource(bitmap.width, bitmap.height, pixels))
                ?: throw TransferFailure("没有识别到二维码，请选择清晰的原图。")
        } finally {
            bitmap.recycle()
            pixels.fill(0)
        }
    }
}
