package top.yukonga.authix.platform

import androidx.compose.runtime.Composable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.AppKit.NSModalResponseOK
import platform.AppKit.NSOpenPanel
import platform.AppKit.NSSavePanel
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.NSURL
import top.yukonga.authix.icons.IconPackParser
import top.yukonga.authix.transfer.AccountInput
import top.yukonga.authix.transfer.AccountOutput
import top.yukonga.authix.transfer.BackupInput
import top.yukonga.authix.transfer.BackupOutput
import top.yukonga.authix.transfer.IconPackInput
import top.yukonga.authix.transfer.ImageInput
import top.yukonga.authix.transfer.QrMatrix
import top.yukonga.authix.transfer.SelectedFile
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.transfer.backup.BackupV1
import top.yukonga.authix.transfer.plain.AccountFiles
import top.yukonga.authix.transfer.plain.AccountFormat
import top.yukonga.authix.ui.AuthixState

class MacosTransfers(
    private val stateProvider: () -> AuthixState,
) : TransferHost {
    override val supportsCamera: Boolean = false

    private var pickerGeneration: Long? = null
    val isPickerActive: Boolean get() = pickerGeneration == stateProvider().epoch

    override fun openBackup() {
        openPanel { url -> BackupInput { AppleStorage.readBoundedFile(url, BackupV1.MAX_BYTES) } }
    }

    override fun createBackup() {
        savePanel("Authix-${todayIso()}.authix") { url ->
            BackupOutput { data -> AppleStorage.writeVerifiedFile(url, data, encrypted = true) }
        }
    }

    override fun openAccounts() {
        openPanel { url -> AccountInput { AppleStorage.readBoundedFile(url, AccountFiles.MAX_BYTES) } }
    }

    override fun createAccounts(format: AccountFormat) {
        savePanel("Authix-${todayIso()}.${format.name.lowercase()}") { url ->
            AccountOutput(format) { data -> AppleStorage.writeVerifiedFile(url, data, encrypted = false) }
        }
    }

    override fun openIconPack() {
        openPanel { url -> IconPackInput { AppleStorage.readBoundedFile(url, IconPackParser.MAX_PACK_BYTES) } }
    }

    override fun chooseImage() {
        openPanel { url ->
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

    override suspend fun encode(value: String): QrMatrix =
        withContext(Dispatchers.Default) { AppleQrImages.encode(value) }

    @Composable
    override fun Camera() = Unit

    private fun openPanel(map: (NSURL) -> SelectedFile) {
        val state = stateProvider()
        val request = state.epoch
        pickerGeneration = request
        val panel = NSOpenPanel.openPanel().apply {
            canChooseFiles = true
            canChooseDirectories = false
            allowsMultipleSelection = false
        }
        panel.beginWithCompletionHandler { response ->
            pickerGeneration = null
            if (response == NSModalResponseOK) {
                panel.URL?.let { url -> state.selectedFile(request, map(url)) }
            }
        }
    }

    private fun savePanel(defaultName: String, map: (NSURL) -> SelectedFile) {
        val state = stateProvider()
        val request = state.epoch
        pickerGeneration = request
        val panel = NSSavePanel.savePanel().apply {
            nameFieldStringValue = defaultName
        }
        panel.beginWithCompletionHandler { response ->
            pickerGeneration = null
            if (response == NSModalResponseOK) {
                panel.URL?.let { url -> state.selectedFile(request, map(url)) }
            }
        }
    }

    private fun todayIso(): String {
        val formatter = NSDateFormatter().apply {
            locale = NSLocale("en_US_POSIX")
            dateFormat = "yyyy-MM-dd"
        }
        return formatter.stringFromDate(NSDate())
    }
}
