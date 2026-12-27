package top.yukonga.authix

import android.Manifest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.authix.qr.QrImages
import top.yukonga.authix.qr.QrScanner
import top.yukonga.authix.storage.readDocument
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.ui.AuthixState

internal class AndroidTransfers(private val activity: FragmentActivity, private val state: AuthixState) : TransferHost {
    private var pending = -1L
    private val image = activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) state.readImage(pending) {
            val data = activity.contentResolver.readDocument(uri, 16 * 1024 * 1024)
            try {
                withContext(Dispatchers.Default) { QrImages.image(data) }
            } finally {
                data.fill(0)
            }
        }
    }
    private val permission = activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        state.permission(pending, granted)
    }

    override fun chooseImage() {
        pending = state.epoch
        image.launch(arrayOf("image/*"))
    }

    override fun requestCamera() {
        pending = state.epoch
        permission.launch(Manifest.permission.CAMERA)
    }

    override suspend fun encode(value: String) = withContext(Dispatchers.Default) { QrImages.encode(value) }

    @Composable override fun Camera() {
        QrScanner(activity, state::scanned, state::cameraFailed)
    }
}
