package top.yukonga.authix.icons

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import org.jetbrains.skia.svg.SVGDOM
import org.jetbrains.skia.svg.SVGLength
import org.jetbrains.skia.svg.SVGLengthUnit
import org.jetbrains.skia.svg.SVGPreserveAspectRatio
import org.jetbrains.skia.svg.SVGPreserveAspectRatioAlign
import org.jetbrains.skia.svg.SVGPreserveAspectRatioScale

actual fun decodeIconBitmap(bytes: ByteArray, isSvg: Boolean, sizePx: Int): ImageBitmap? {
    val target = sizePx.coerceIn(32, 512)
    return if (isSvg) decodeSvg(bytes, target) else decodeRaster(bytes)
}

private fun decodeSvg(bytes: ByteArray, sizePx: Int): ImageBitmap? {
    val data = Data.makeFromBytes(bytes)
    var dom: SVGDOM? = null
    var surface: Surface? = null
    return try {
        dom = SVGDOM(data)
        val root = dom.root
        if (root != null) {
            if (root.viewBox == null) {
                val w = root.width.value
                val h = root.height.value
                if (w > 0f && h > 0f) {
                    root.viewBox = org.jetbrains.skia.Rect.makeWH(w, h)
                }
            }
            root.width = SVGLength(100f, SVGLengthUnit.PERCENTAGE)
            root.height = SVGLength(100f, SVGLengthUnit.PERCENTAGE)
            root.preserveAspectRatio = SVGPreserveAspectRatio(
                SVGPreserveAspectRatioAlign.XMID_YMID,
                SVGPreserveAspectRatioScale.MEET,
            )
        }
        dom.setContainerSize(sizePx.toFloat(), sizePx.toFloat())
        surface = Surface.makeRasterN32Premul(sizePx, sizePx)
        dom.render(surface.canvas)
        val snapshot = surface.makeImageSnapshot()
        try {
            snapshot.toComposeImageBitmap()
        } finally {
            snapshot.close()
        }
    } catch (_: Exception) {
        null
    } finally {
        surface?.close()
        dom?.close()
        data.close()
    }
}

private fun decodeRaster(bytes: ByteArray): ImageBitmap? = try {
    val image = Image.makeFromEncoded(bytes)
    try {
        if (image.width !in 1..4096 || image.height !in 1..4096) return null
        image.toComposeImageBitmap()
    } finally {
        image.close()
    }
} catch (_: Exception) {
    null
}
