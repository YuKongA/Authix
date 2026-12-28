package top.yukonga.authix.storage

import android.content.ContentResolver
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason
import top.yukonga.authix.transfer.backup.BackupV1
import java.io.IOException

/** Only a freshly created, empty document is eligible. Do not truncate another backup. */
internal suspend fun ContentResolver.writeBackup(uri: Uri, ciphertext: ByteArray) = withContext(Dispatchers.IO) {
    if (uri.scheme != ContentResolver.SCHEME_CONTENT) throw TransferFailure(Reason.LOCAL_FOLDER_REQUIRED)
    try {
        val empty = openInputStream(uri)?.use { it.read() == -1 } ?: throw IOException()
        if (!empty) throw TransferFailure(Reason.FILE_NOT_EMPTY)
        currentCoroutineContext().ensureActive()
        val stream = openOutputStream(uri, "w") ?: throw IOException()
        stream.use { it.write(ciphertext) }
        if (!readDocument(uri, BackupV1.MAX_BYTES).contentEquals(ciphertext)) {
            throw TransferFailure(Reason.BACKUP_VERIFY)
        }
    } catch (_: IOException) {
        throw TransferFailure(Reason.BACKUP_WRITE)
    } catch (_: SecurityException) {
        throw TransferFailure(Reason.FILE_WRITE_DENIED)
    }
}
