package top.yukonga.authix

import android.Manifest
import android.content.ContentResolver
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.authix.icons.IconPackParser
import top.yukonga.authix.qr.QrImages
import top.yukonga.authix.qr.QrScanner
import top.yukonga.authix.security.AppVisibility
import top.yukonga.authix.storage.readDocument
import top.yukonga.authix.storage.writeDocument
import top.yukonga.authix.transfer.AccountInput
import top.yukonga.authix.transfer.AccountOutput
import top.yukonga.authix.transfer.BackupInput
import top.yukonga.authix.transfer.BackupOutput
import top.yukonga.authix.transfer.IconPackInput
import top.yukonga.authix.transfer.ImageInput
import top.yukonga.authix.transfer.SelectedFile
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.transfer.backup.BackupV1
import top.yukonga.authix.transfer.plain.AccountFiles
import top.yukonga.authix.transfer.plain.AccountFormat

internal class AndroidTransfers(private val activity: FragmentActivity, private val model: AppVisibility) : TransferHost {
    private val state get() = model.state
    private var pending by model::pickerGeneration

    // A null result is a cancellation. Consume it too so later pauses aren't mistaken for a picker.
    private inline fun document(uri: Uri?, file: (ContentResolver, Uri) -> SelectedFile) {
        val request = model.takePickerRequest() ?: return
        if (uri != null) state.selectedFile(request, file(activity.applicationContext.contentResolver, uri))
    }

    private val image = activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { result ->
        document(result) { resolver, uri ->
            ImageInput {
                val data = resolver.readDocument(uri, 16 * 1024 * 1024)
                try {
                    withContext(Dispatchers.Default) { QrImages.image(data) }
                } finally {
                    data.fill(0)
                }
            }
        }
    }
    private val readBackup = activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { result ->
        document(result) { resolver, uri -> BackupInput { resolver.readDocument(uri, BackupV1.MAX_BYTES) } }
    }
    private val export = activity.registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { result ->
        document(result) { resolver, uri -> BackupOutput { data -> resolver.writeDocument(uri, data, encrypted = true) } }
    }
    private val permission = activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val request = model.takePickerRequest() ?: return@registerForActivityResult
        state.permission(request, granted)
    }

    private val readAccounts = activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { result ->
        document(result) { resolver, uri -> AccountInput { resolver.readDocument(uri, AccountFiles.MAX_BYTES) } }
    }
    private val readIconPack = activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { result ->
        document(result) { resolver, uri -> IconPackInput { resolver.readDocument(uri, IconPackParser.MAX_PACK_BYTES) } }
    }
    // A launcher per MIME type also survives rotation without storing the requested format or a URI.
    private val createJson = accountWriter(AccountFormat.JSON, "application/json")
    private val createCsv = accountWriter(AccountFormat.CSV, "text/csv")
    private val createText = accountWriter(AccountFormat.TXT, "text/plain")

    private fun accountWriter(format: AccountFormat, mime: String) =
        activity.registerForActivityResult(ActivityResultContracts.CreateDocument(mime)) { result ->
            document(result) { resolver, uri ->
                AccountOutput(format) { data -> resolver.writeDocument(uri, data, encrypted = false) }
            }
        }

    override fun openAccounts() {
        pending = state.epoch
        // Cloud and local document providers frequently report text files as application/octet-stream.
        readAccounts.launch(arrayOf("*/*"))
    }

    override fun openIconPack() {
        pending = state.epoch
        readIconPack.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "*/*"))
    }

    override fun createAccounts(format: AccountFormat) {
        pending = state.epoch
        val launcher = when (format) {
            AccountFormat.JSON -> createJson
            AccountFormat.CSV -> createCsv
            AccountFormat.TXT -> createText
        }
        launcher.launch("Authix-${java.time.LocalDate.now()}.${format.name.lowercase()}")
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
