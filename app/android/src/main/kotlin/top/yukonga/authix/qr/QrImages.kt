package top.yukonga.authix.qr

import android.graphics.BitmapFactory
import com.google.zxing.LuminanceSource
import com.google.zxing.RGBLuminanceSource
import top.yukonga.authix.transfer.QrMatrix
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason

internal object QrImages {
    fun encode(value: String): QrMatrix = QrCodeEncoder.encode(value)

    fun decode(source: LuminanceSource): String? = QrCodeEncoder.decode(source)

    fun image(data: ByteArray): String {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, options)
        if (options.outWidth !in 1..16384 || options.outHeight !in 1..16384) {
            throw TransferFailure(Reason.IMAGE_INVALID)
        }
        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 2048) {
            options.inSampleSize *= 2
        }
        val bitmap = BitmapFactory.decodeByteArray(data, 0, data.size, options) ?: throw TransferFailure(Reason.IMAGE_READ)
        val pixels = IntArray(bitmap.width * bitmap.height)
        try {
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            return decode(RGBLuminanceSource(bitmap.width, bitmap.height, pixels))
                ?: throw TransferFailure(Reason.QR_NOT_FOUND)
        } finally {
            bitmap.recycle()
            pixels.fill(0)
        }
    }
}
