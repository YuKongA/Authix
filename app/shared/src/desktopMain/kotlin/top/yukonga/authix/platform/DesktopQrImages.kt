package top.yukonga.authix.platform

import com.google.zxing.RGBLuminanceSource
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import top.yukonga.authix.qr.QrCodeDecoder
import top.yukonga.authix.qr.QrEncoder
import top.yukonga.authix.transfer.QrMatrix
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason

object DesktopQrImages {
    fun encode(value: String): QrMatrix = QrEncoder.encode(value)

    fun image(data: ByteArray): String {
        val decoded = try {
            Image.makeFromEncoded(data)
        } catch (_: Exception) {
            throw TransferFailure(Reason.IMAGE_INVALID)
        }
        try {
            val srcWidth = decoded.width
            val srcHeight = decoded.height
            if (srcWidth !in 1..16384 || srcHeight !in 1..16384) {
                throw TransferFailure(Reason.IMAGE_INVALID)
            }
            var subsampling = 1
            while (maxOf(srcWidth, srcHeight) / subsampling > 2048) {
                subsampling *= 2
            }
            val w = maxOf(1, srcWidth / subsampling)
            val h = maxOf(1, srcHeight / subsampling)
            val info = ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL)
            val bitmap = Bitmap()
            val pixels = IntArray(w * h)
            var bytes: ByteArray? = null
            try {
                bitmap.allocPixels(info)
                val surface = Surface.makeRaster(info)
                try {
                    surface.canvas.clear(0xFFFFFFFF.toInt())
                    surface.canvas.drawImageRect(decoded, Rect.makeWH(w.toFloat(), h.toFloat()))
                    if (!surface.readPixels(bitmap, 0, 0)) {
                        throw TransferFailure(Reason.IMAGE_READ)
                    }
                } finally {
                    surface.close()
                }
                val raw = bitmap.readPixels(info, w * 4, 0, 0) ?: throw TransferFailure(Reason.IMAGE_READ)
                bytes = raw
                for (i in 0 until w * h) {
                    val o = i * 4
                    val b = raw[o].toInt() and 0xFF
                    val g = raw[o + 1].toInt() and 0xFF
                    val r = raw[o + 2].toInt() and 0xFF
                    val a = raw[o + 3].toInt() and 0xFF
                    pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
                return QrCodeDecoder.decode(RGBLuminanceSource(w, h, pixels))
                    ?: throw TransferFailure(Reason.QR_NOT_FOUND)
            } finally {
                bytes?.fill(0)
                pixels.fill(0)
                bitmap.close()
            }
        } catch (failure: TransferFailure) {
            throw failure
        } catch (_: Exception) {
            throw TransferFailure(Reason.IMAGE_READ)
        } finally {
            decoded.close()
        }
    }
}
