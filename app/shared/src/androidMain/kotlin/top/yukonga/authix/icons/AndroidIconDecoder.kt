package top.yukonga.authix.icons

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.caverock.androidsvg.PreserveAspectRatio
import com.caverock.androidsvg.SVG

actual fun decodeIconBitmap(bytes: ByteArray, isSvg: Boolean, sizePx: Int): ImageBitmap? {
    val target = sizePx.coerceIn(32, 512)
    return if (isSvg) decodeSvg(bytes, target) else decodeRaster(bytes, target)
}

private fun decodeSvg(bytes: ByteArray, sizePx: Int): ImageBitmap? = try {
    val svg = SVG.getFromInputStream(bytes.inputStream())
    val viewBox = svg.documentViewBox
    if (viewBox == null) {
        val docW = svg.documentWidth
        val docH = svg.documentHeight
        if (docW > 0f && docH > 0f) {
            svg.setDocumentViewBox(0f, 0f, docW, docH)
        }
    }
    svg.setDocumentWidth(sizePx.toFloat())
    svg.setDocumentHeight(sizePx.toFloat())
    svg.documentPreserveAspectRatio = PreserveAspectRatio.LETTERBOX
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    svg.renderToCanvas(canvas)
    bitmap.asImageBitmap()
} catch (_: Exception) {
    null
}

private fun decodeRaster(bytes: ByteArray, sizePx: Int): ImageBitmap? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth !in 1..4096 || bounds.outHeight !in 1..4096) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= sizePx) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
} catch (_: Exception) {
    null
}
