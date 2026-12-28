package top.yukonga.authix.transfer

import androidx.compose.runtime.Composable
import top.yukonga.authix.transfer.plain.AccountFormat

sealed interface SelectedFile
fun interface ImageInput : SelectedFile { suspend fun read(): String }
fun interface BackupInput : SelectedFile { suspend fun read(): ByteArray }
fun interface BackupOutput : SelectedFile { suspend fun write(data: ByteArray) }
fun interface AccountInput : SelectedFile { suspend fun read(): ByteArray }

/** The writer borrows the plaintext only for the duration of the call. */
class AccountOutput(val format: AccountFormat, val write: suspend (ByteArray) -> Unit) : SelectedFile

interface TransferHost {
    fun openBackup()
    fun createBackup()
    fun openAccounts()
    fun createAccounts(format: AccountFormat)
    fun chooseImage()
    fun requestCamera()
    suspend fun encode(value: String): QrMatrix
    @Composable fun Camera()
}

class QrMatrix(val side: Int, val pixels: BooleanArray) {
    fun clear() = pixels.fill(false)
}
