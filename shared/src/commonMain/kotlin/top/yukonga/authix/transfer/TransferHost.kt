package top.yukonga.authix.transfer

import androidx.compose.runtime.Composable

interface TransferHost {
    fun chooseImage()
    fun requestCamera()
    suspend fun encode(value: String): QrMatrix
    @Composable fun Camera()
}

class QrMatrix(val side: Int, val pixels: BooleanArray) {
    fun clear() = pixels.fill(false)
}
