package top.yukonga.authix.platform

import androidx.compose.runtime.Composable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.authix.icons.IconPackParser
import top.yukonga.authix.storage.readBoundedDocument
import top.yukonga.authix.storage.writeVerifiedDocument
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
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.time.LocalDate

interface DesktopFilePicker {
    suspend fun openFile(title: String, extensions: List<String>? = null): File?
    suspend fun saveFile(title: String, suggestedName: String, extension: String): File?
}

class DesktopTransfers(
    private val scope: CoroutineScope,
    private val stateProvider: () -> AuthixState,
    private val pickerProvider: () -> DesktopFilePicker? = { null },
) : TransferHost {
    override val supportsCamera: Boolean = false

    private var pickerGeneration: Long? = null
    val isPickerActive: Boolean get() = pickerGeneration == stateProvider().epoch

    override fun openBackup() {
        launchOpenDialog("Open Backup", extensions = null) { file ->
            BackupInput { readBoundedDocument(BackupV1.MAX_BYTES) { FileInputStream(file) } }
        }
    }

    override fun createBackup() {
        launchSaveDialog("Save Backup", "Authix-${LocalDate.now()}", "authix") { file ->
            BackupOutput { data -> writeFileVerified(file, data, encrypted = true) }
        }
    }

    override fun openAccounts() {
        launchOpenDialog("Import Accounts", extensions = null) { file ->
            AccountInput { readBoundedDocument(AccountFiles.MAX_BYTES) { FileInputStream(file) } }
        }
    }

    override fun createAccounts(format: AccountFormat) {
        val ext = format.name.lowercase()
        launchSaveDialog("Export Accounts", "Authix-${LocalDate.now()}", ext) { file ->
            AccountOutput(format) { data -> writeFileVerified(file, data, encrypted = false) }
        }
    }

    override fun openIconPack() {
        launchOpenDialog("Import Icon Pack", listOf("zip")) { file ->
            IconPackInput { readBoundedDocument(IconPackParser.MAX_PACK_BYTES) { FileInputStream(file) } }
        }
    }

    override fun chooseImage() {
        launchOpenDialog("Choose QR Image", listOf("png", "jpg", "jpeg", "webp", "bmp", "gif")) { file ->
            ImageInput {
                val data = readBoundedDocument(16 * 1024 * 1024) { FileInputStream(file) }
                try {
                    withContext(Dispatchers.Default) { DesktopQrImages.image(data) }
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
        withContext(Dispatchers.Default) { DesktopQrImages.encode(value) }

    @Composable
    override fun Camera() = Unit

    private fun launchOpenDialog(
        title: String,
        extensions: List<String>?,
        toSelectedFile: (File) -> SelectedFile,
    ) {
        if (pickerGeneration != null) return
        val picker = pickerProvider() ?: return
        val state = stateProvider()
        val request = state.epoch
        pickerGeneration = request
        scope.launch {
            val selected = try {
                picker.openFile(title, extensions)
            } finally {
                if (pickerGeneration == request) pickerGeneration = null
            }
            if (selected != null) {
                state.selectedFile(request, toSelectedFile(selected))
            }
        }
    }

    private fun launchSaveDialog(
        title: String,
        suggestedName: String,
        extension: String,
        toSelectedFile: (File) -> SelectedFile,
    ) {
        if (pickerGeneration != null) return
        val picker = pickerProvider() ?: return
        val state = stateProvider()
        val request = state.epoch
        pickerGeneration = request
        scope.launch {
            val selected = try {
                picker.saveFile(title, suggestedName, extension)
            } finally {
                if (pickerGeneration == request) pickerGeneration = null
            }
            if (selected != null) {
                state.selectedFile(request, toSelectedFile(selected))
            }
        }
    }

    private suspend fun writeFileVerified(file: File, data: ByteArray, encrypted: Boolean) = withContext(Dispatchers.IO) {
        writeVerifiedDocument(
            data = data,
            encrypted = encrypted,
            read = { if (file.exists()) FileInputStream(file) else ByteArrayInputStream(ByteArray(0)) },
            write = { mode ->
                file.parentFile?.mkdirs()
                if (mode == "wt") {
                    FileOutputStream(file, false)
                } else {
                    FileOutputStream(file, false).also { DesktopStorage.restrictFile(file) }
                }
            },
        )
    }
}
