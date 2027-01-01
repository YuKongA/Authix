package top.yukonga.authix.qr

import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.FragmentActivity
import com.google.zxing.PlanarYUVLuminanceSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.isActive
import java.util.concurrent.atomic.AtomicBoolean

@Composable
internal fun QrScanner(activity: FragmentActivity, onRead: (String) -> Unit, onFailure: () -> Unit) {
    val currentOnRead by rememberUpdatedState(onRead)
    val currentOnFailure by rememberUpdatedState(onFailure)
    val view = remember(activity) { PreviewView(activity).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    AndroidView(factory = { view }, modifier = Modifier)
    LaunchedEffect(view) {
        val sent = AtomicBoolean()
        val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
        val preview = Preview.Builder().build().apply { setSurfaceProvider(view.surfaceProvider) }
        var provider: ProcessCameraProvider? = null
        try {
            provider = ProcessCameraProvider.awaitInstance(activity)
            val back = CameraSelector.DEFAULT_BACK_CAMERA
            val selector = if (provider.hasCamera(back)) back else CameraSelector.DEFAULT_FRONT_CAMERA
            var luma = byteArrayOf()
            analysis.setAnalyzer(Dispatchers.Default.asExecutor()) { frame ->
                try {
                    if (!isActive || sent.get()) return@setAnalyzer
                    val plane = frame.planes.first()
                    val buffer = plane.buffer
                    val stride = plane.rowStride
                    // Some HALs omit padding after the last scanline.
                    if (luma.size != stride * frame.height) luma = ByteArray(stride * frame.height)
                    buffer.get(luma, 0, minOf(buffer.remaining(), luma.size))
                    val source = PlanarYUVLuminanceSource(luma, stride, frame.height, 0, 0, frame.width, frame.height, false)
                    val value = QrImages.decode(source) ?: return@setAnalyzer
                    if (sent.compareAndSet(false, true)) activity.mainExecutor.execute { if (isActive) currentOnRead(value) }
                } finally {
                    luma.fill(0)
                    frame.close()
                }
            }
            provider.bindToLifecycle(activity, selector, preview, analysis)
            awaitCancellation()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Camera service, permissions and binding can fail independently of the UI.
            currentOnFailure()
        } finally {
            analysis.clearAnalyzer()
            provider?.unbind(preview, analysis)
        }
    }
}
