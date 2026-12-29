package top.yukonga.authix.platform

import com.google.zxing.RGBLuminanceSource
import top.yukonga.authix.qr.QrCodeDecoder
import top.yukonga.authix.qr.QrEncoder
import top.yukonga.authix.transfer.QrMatrix
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO

object DesktopQrImages {
    fun encode(value: String): QrMatrix = QrEncoder.encode(value)

    fun image(data: ByteArray): String {
        val stream = ImageIO.createImageInputStream(ByteArrayInputStream(data))
            ?: throw TransferFailure(Reason.IMAGE_INVALID)
        val readers = ImageIO.getImageReaders(stream)
        if (!readers.hasNext()) {
            stream.close()
            throw TransferFailure(Reason.IMAGE_INVALID)
        }
        val reader = readers.next()
        try {
            reader.input = stream
            val width = reader.getWidth(0)
            val height = reader.getHeight(0)
            if (width !in 1..16384 || height !in 1..16384) {
                throw TransferFailure(Reason.IMAGE_INVALID)
            }
            val param = reader.defaultReadParam
            var subsampling = 1
            while (maxOf(width, height) / subsampling > 2048) {
                subsampling *= 2
            }
            if (subsampling > 1) {
                param.setSourceSubsampling(subsampling, subsampling, 0, 0)
            }
            val image = reader.read(0, param) ?: throw TransferFailure(Reason.IMAGE_READ)
            val w = image.width
            val h = image.height
            val pixels = IntArray(w * h)
            try {
                image.getRGB(0, 0, w, h, pixels, 0, w)
                return QrCodeDecoder.decode(RGBLuminanceSource(w, h, pixels))
                    ?: throw TransferFailure(Reason.QR_NOT_FOUND)
            } finally {
                pixels.fill(0)
            }
        } catch (failure: TransferFailure) {
            throw failure
        } catch (_: Exception) {
            throw TransferFailure(Reason.IMAGE_READ)
        } finally {
            reader.dispose()
            stream.close()
        }
    }
}
