package top.yukonga.authix.storage

import android.content.ContentResolver
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason
import java.io.ByteArrayOutputStream
import java.io.IOException

internal suspend fun ContentResolver.readDocument(uri: Uri, limit: Int): ByteArray = withContext(Dispatchers.IO) {
    if (uri.scheme != ContentResolver.SCHEME_CONTENT) throw TransferFailure(Reason.LOCAL_FILE_REQUIRED)
    try {
        val stream = openInputStream(uri) ?: throw IOException()
        stream.use { input ->
            val result = ByteArrayOutputStream()
            val chunk = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(chunk)
                if (n == -1) break
                if (result.size() + n > limit) throw TransferFailure(Reason.FILE_SIZE_LIMIT)
                result.write(chunk, 0, n)
            }
            result.toByteArray()
        }
    } catch (_: IOException) {
        throw TransferFailure(Reason.FILE_READ)
    } catch (_: SecurityException) {
        throw TransferFailure(Reason.FILE_READ_DENIED)
    }
}
