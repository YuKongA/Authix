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
import top.yukonga.authix.storage.writeBackup
import top.yukonga.authix.transfer.BackupInput
import top.yukonga.authix.transfer.BackupOutput
import top.yukonga.authix.transfer.ImageInput
import top.yukonga.authix.transfer.backup.BackupV1
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.security.AppVisibility

internal class AndroidTransfers(private val activity: FragmentActivity, private val model: AppVisibility) : TransferHost {
    private val state get() = model.state
    private var pending by model::pickerGeneration
    private val image = activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || pending < 0) return@registerForActivityResult
        val resolver = activity.applicationContext.contentResolver
        state.selectedFile(pending, ImageInput {
            val data = resolver.readDocument(uri, 16 * 1024 * 1024)
            try {
                withContext(Dispatchers.Default) { QrImages.image(data) }
            } finally {
                data.fill(0)
            }
        })
    }
    private val readBackup = activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || pending < 0) return@registerForActivityResult
        val resolver = activity.applicationContext.contentResolver
        state.selectedFile(pending, BackupInput { resolver.readDocument(uri, BackupV1.MAX_BYTES) })
    }
    private val export = activity.registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri == null || pending < 0) return@registerForActivityResult
        val resolver = activity.applicationContext.contentResolver
        state.selectedFile(pending, BackupOutput { data -> resolver.writeBackup(uri, data) })
    }
    private val permission = activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        state.permission(pending, granted)
    }

    override fun openBackup() {
        pending = state.epoch
        readBackup.launch(arrayOf("*/*"))
    }

    override fun createBackup() {
        pending = state.epoch
        export.launch("Authix-${java.time.LocalDate.now()}.authix")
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
