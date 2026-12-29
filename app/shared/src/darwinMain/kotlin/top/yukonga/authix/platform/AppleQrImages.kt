@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package top.yukonga.authix.platform

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGColorSpaceCreateDeviceGray
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreImage.CIContext
import platform.CoreImage.CIDetector
import platform.CoreImage.CIDetectorAccuracy
import platform.CoreImage.CIDetectorAccuracyHigh
import platform.CoreImage.CIDetectorTypeQRCode
import platform.CoreImage.CIFilter
import platform.CoreImage.CIImage
import platform.CoreImage.CIQRCodeFeature
import platform.CoreImage.createCGImage
import platform.CoreImage.filterWithName
import platform.Foundation.setValue
import top.yukonga.authix.transfer.QrMatrix
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason

internal object AppleQrImages {
    fun encode(value: String): QrMatrix {
        val input = value.encodeToByteArray()
        val filter = CIFilter.filterWithName("CIQRCodeGenerator")
            ?: throw TransferFailure(Reason.QR_EXPORT)
        try {
            filter.setValue(input.toNSData(), forKey = "inputMessage")
            filter.setValue("M", forKey = "inputCorrectionLevel")
        } finally {
            input.fill(0)
        }
        val image = filter.outputImage ?: throw TransferFailure(Reason.QR_CAPACITY)
        val width = image.extent.useContents { size.width.toInt() }
        val height = image.extent.useContents { size.height.toInt() }
        if (width <= 0 || width != height) throw TransferFailure(Reason.QR_CAPACITY)

        val context = CIContext.contextWithOptions(null)
        val cgImage = context.createCGImage(image, fromRect = image.extent)
            ?: throw TransferFailure(Reason.QR_EXPORT)
        val gray = ByteArray(width * height)
        val colorSpace = CGColorSpaceCreateDeviceGray()
        try {
            gray.usePinned { pin ->
                val bitmap = CGBitmapContextCreate(
                    data = pin.addressOf(0),
                    width = width.toULong(),
                    height = height.toULong(),
                    bitsPerComponent = 8u,
                    bytesPerRow = width.toULong(),
                    space = colorSpace,
                    bitmapInfo = 0u,
                ) ?: throw TransferFailure(Reason.QR_EXPORT)
                try {
                    CGContextDrawImage(bitmap, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()), cgImage)
                } finally {
                    CGContextRelease(bitmap)
                }
            }
            val pixels = BooleanArray(width * height) { (gray[it].toInt() and 0xff) < 128 }
            return QrMatrix(width, pixels)
        } finally {
            gray.fill(0)
            if (colorSpace != null) CGColorSpaceRelease(colorSpace)
            CGImageRelease(cgImage)
        }
    }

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
