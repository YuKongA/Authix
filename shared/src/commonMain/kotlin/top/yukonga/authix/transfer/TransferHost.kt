package top.yukonga.authix.transfer

import androidx.compose.runtime.Composable

sealed interface SelectedFile
fun interface ImageInput : SelectedFile { suspend fun read(): String }
fun interface BackupInput : SelectedFile { suspend fun read(): ByteArray }
fun interface BackupOutput : SelectedFile { suspend fun write(data: ByteArray) }

interface TransferHost {
    fun openBackup()
    fun createBackup()
    fun chooseImage()
    fun requestCamera()
    suspend fun encode(value: String): QrMatrix
    @Composable fun Camera()
}

class QrMatrix(val side: Int, val pixels: BooleanArray) {
    fun clear() = pixels.fill(false)
}
