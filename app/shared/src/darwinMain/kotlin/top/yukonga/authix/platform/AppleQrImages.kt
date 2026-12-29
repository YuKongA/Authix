@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package top.yukonga.authix.platform

import kotlinx.cinterop.useContents
import platform.CoreImage.CIContext
import platform.CoreImage.CIDetector
import platform.CoreImage.CIDetectorAccuracy
import platform.CoreImage.CIDetectorAccuracyHigh
import platform.CoreImage.CIDetectorTypeQRCode
import platform.CoreImage.CIImage
import platform.CoreImage.CIQRCodeFeature
import top.yukonga.authix.qr.QrEncoder
import top.yukonga.authix.transfer.QrMatrix
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason

internal object AppleQrImages {
    fun encode(value: String): QrMatrix = QrEncoder.encode(value)

    fun decodeImage(data: ByteArray): String {
        val image = CIImage.imageWithData(data.toNSData()) ?: throw TransferFailure(Reason.IMAGE_INVALID)
        val width = image.extent.useContents { size.width.toInt() }
        val height = image.extent.useContents { size.height.toInt() }
        if (width !in 1..16384 || height !in 1..16384) throw TransferFailure(Reason.IMAGE_INVALID)
        val detector = CIDetector.detectorOfType(
            type = CIDetectorTypeQRCode,
            context = CIContext.contextWithOptions(null),
            options = mapOf(CIDetectorAccuracy to CIDetectorAccuracyHigh),
        ) ?: throw TransferFailure(Reason.IMAGE_READ)
        val features = detector.featuresInImage(image)
        val feature = features.firstOrNull { it is CIQRCodeFeature } as? CIQRCodeFeature
            ?: throw TransferFailure(Reason.QR_NOT_FOUND)
        return feature.messageString ?: throw TransferFailure(Reason.QR_NOT_FOUND)
    }
}
