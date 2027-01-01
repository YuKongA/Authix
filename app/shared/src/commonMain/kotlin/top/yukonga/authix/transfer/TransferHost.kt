package top.yukonga.authix.transfer

import androidx.compose.runtime.Composable
import top.yukonga.authix.transfer.plain.AccountFormat

interface TransferHost {
    val supportsCamera: Boolean get() = true
    fun openBackup()
    fun createBackup()
    fun openAccounts()
    fun createAccounts(format: AccountFormat)
    fun openIconPack()
    fun chooseImage()
    fun requestCamera()
    suspend fun encode(value: String): QrMatrix

    @Composable fun Camera()
}
