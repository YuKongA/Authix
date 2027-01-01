package top.yukonga.authix.platform

import androidx.compose.runtime.Composable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSFileManager
import platform.Foundation.NSLocale
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UIKit.UIWindowScene
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.darwin.NSObject
import top.yukonga.authix.icons.IconPackParser
import top.yukonga.authix.transfer.AccountInput
import top.yukonga.authix.transfer.AccountOutput
import top.yukonga.authix.transfer.BackupInput
import top.yukonga.authix.transfer.BackupOutput
import top.yukonga.authix.transfer.IconPackInput
import top.yukonga.authix.transfer.ImageInput
import top.yukonga.authix.transfer.QrMatrix
import top.yukonga.authix.transfer.SelectedFile
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.transfer.backup.BackupV1
import top.yukonga.authix.transfer.plain.AccountFiles
import top.yukonga.authix.transfer.plain.AccountFormat
import top.yukonga.authix.ui.AuthixState

class IosTransfers(
    private val stateProvider: () -> AuthixState,
) : TransferHost {
    override val supportsCamera: Boolean = false

    private var pickerGeneration: Long? = null
    private var activeDelegate: PickerDelegate? = null
    val isPickerActive: Boolean get() = pickerGeneration == stateProvider().epoch

    override fun openBackup() {
        presentOpenPicker(listOf(UTTypeItem)) { url ->
            BackupInput { AppleStorage.readBoundedFile(url, BackupV1.MAX_BYTES) }
        }
    }

    override fun createBackup() {
        presentExportPicker(
            filename = "Authix-${todayIso()}.authix",
            onFailed = { BackupOutput { throw TransferFailure(Reason.BACKUP_WRITE) } },
        ) { url ->
            BackupOutput { data -> AppleStorage.writeVerifiedFile(url, data, encrypted = true) }
        }
    }

    override fun openAccounts() {
        presentOpenPicker(listOf(UTTypeItem)) { url ->
            AccountInput { AppleStorage.readBoundedFile(url, AccountFiles.MAX_BYTES) }
        }
    }

    override fun createAccounts(format: AccountFormat) {
        val name = "Authix-${todayIso()}.${format.name.lowercase()}"
        presentExportPicker(
            filename = name,
            onFailed = { AccountOutput(format) { throw TransferFailure(Reason.ACCOUNT_FILE_WRITE) } },
        ) { url ->
            AccountOutput(format) { data -> AppleStorage.writeVerifiedFile(url, data, encrypted = false) }
        }
    }

    override fun openIconPack() {
        presentOpenPicker(listOf(UTTypeItem)) { url ->
            IconPackInput { AppleStorage.readBoundedFile(url, IconPackParser.MAX_PACK_BYTES) }
        }
    }

    override fun chooseImage() {
        presentOpenPicker(listOf(UTTypeImage)) { url ->
            ImageInput {
                val data = AppleStorage.readBoundedFile(url, 16 * 1024 * 1024)
                try {
                    withContext(Dispatchers.Default) { AppleQrImages.decodeImage(data) }
                } finally {
                    data.fill(0)
                }
            }
        }
    }

    override fun requestCamera() {
        val state = stateProvider()
        state.permission(state.epoch, granted = false)
    }

    override suspend fun encode(value: String): QrMatrix = withContext(Dispatchers.Default) { AppleQrImages.encode(value) }

    @Composable
    override fun Camera() = Unit

    private fun presentOpenPicker(types: List<UTType>, map: (NSURL) -> SelectedFile) {
        val controller = topViewController() ?: return
        val state = stateProvider()
        val request = state.epoch
        pickerGeneration = request
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = types)
        picker.allowsMultipleSelection = false
        val delegate = PickerDelegate(
            onPicked = { url ->
                pickerGeneration = null
                activeDelegate = null
                if (url != null) state.selectedFile(request, map(url))
            },
            onCancelled = {
                pickerGeneration = null
                activeDelegate = null
            },
        )
        activeDelegate = delegate
        picker.delegate = delegate
        controller.presentViewController(picker, animated = true, completion = null)
    }

    private fun presentExportPicker(
        filename: String,
        onFailed: () -> SelectedFile,
        map: (NSURL) -> SelectedFile,
    ) {
        val controller = topViewController() ?: return
        val state = stateProvider()
        val request = state.epoch
        val tempPath = "${NSTemporaryDirectory()}$filename"
        val manager = NSFileManager.defaultManager
        manager.removeItemAtPath(tempPath, null)
        if (!manager.createFileAtPath(tempPath, contents = null, attributes = null)) {
            state.selectedFile(request, onFailed())
            return
        }
        val tempUrl = NSURL.fileURLWithPath(tempPath)
        pickerGeneration = request
        val picker = UIDocumentPickerViewController(forExportingURLs = listOf(tempUrl), asCopy = false)
        val delegate = PickerDelegate(
            onPicked = { url ->
                pickerGeneration = null
                activeDelegate = null
                if (url != null) {
                    state.selectedFile(request, map(url))
                } else {
                    manager.removeItemAtPath(tempPath, null)
                }
            },
            onCancelled = {
                pickerGeneration = null
                activeDelegate = null
                manager.removeItemAtPath(tempPath, null)
            },
        )
        activeDelegate = delegate
        picker.delegate = delegate
        controller.presentViewController(picker, animated = true, completion = null)
    }

    private fun topViewController(): UIViewController? {
        val scene = UIApplication.sharedApplication.connectedScenes.firstOrNull { it is UIWindowScene } as? UIWindowScene
        var top = scene?.keyWindow?.rootViewController ?: return null
        while (top.presentedViewController != null) {
            top = top.presentedViewController!!
        }
        return top
    }

    private fun todayIso(): String {
        val formatter = NSDateFormatter().apply {
            locale = NSLocale("en_US_POSIX")
            dateFormat = "yyyy-MM-dd"
        }
        return formatter.stringFromDate(NSDate())
    }

    private class PickerDelegate(
        private val onPicked: (NSURL?) -> Unit,
        private val onCancelled: () -> Unit,
    ) : NSObject(),
        UIDocumentPickerDelegateProtocol {
        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
            onPicked(didPickDocumentsAtURLs.firstOrNull() as? NSURL)
        }

        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
            onCancelled()
        }
    }
}
