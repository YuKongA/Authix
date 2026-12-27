package top.yukonga.authix.storage

import android.content.ContentResolver
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.backup.BackupV1
import java.io.IOException

/** Only a freshly created, empty document is eligible. Do not truncate another backup. */
internal suspend fun ContentResolver.writeBackup(uri: Uri, ciphertext: ByteArray) = withContext(Dispatchers.IO) {
    if (uri.scheme != ContentResolver.SCHEME_CONTENT) throw TransferFailure("请选择本地目录。")
    try {
        val empty = openInputStream(uri)?.use { it.read() == -1 } ?: throw IOException()
        if (!empty) throw TransferFailure("所选文件已有内容，请另选一个新文件。")
        currentCoroutineContext().ensureActive()
        val stream = openOutputStream(uri, "w") ?: throw IOException()
        stream.use { it.write(ciphertext) }
        if (!readDocument(uri, BackupV1.MAX_BYTES).contentEquals(ciphertext)) {
            throw TransferFailure("回读校验失败。请勿使用这个文件，换一个本地目录重试。")
        }
    } catch (_: IOException) {
        throw TransferFailure("备份未完成，请检查可用空间并换一个新文件重试。")
    } catch (_: SecurityException) {
        throw TransferFailure("无法写入，请重新选择保存位置。")
    }
}
