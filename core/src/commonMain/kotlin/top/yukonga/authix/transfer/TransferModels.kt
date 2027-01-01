package top.yukonga.authix.transfer

import top.yukonga.authix.transfer.plain.AccountFormat

sealed interface SelectedFile
fun interface ImageInput : SelectedFile {
    suspend fun read(): String
}
fun interface BackupInput : SelectedFile {
    suspend fun read(): ByteArray
}
fun interface BackupOutput : SelectedFile {
    suspend fun write(data: ByteArray)
}
fun interface AccountInput : SelectedFile {
    suspend fun read(): ByteArray
}
fun interface IconPackInput : SelectedFile {
    suspend fun read(): ByteArray
}

/** The writer borrows the plaintext only for the duration of the call. */
class AccountOutput(val format: AccountFormat, val write: suspend (ByteArray) -> Unit) : SelectedFile

class QrMatrix(val side: Int, val pixels: BooleanArray) {
    fun clear() = pixels.fill(false)
}
