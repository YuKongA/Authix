package top.yukonga.authix.storage

import android.content.ContentResolver
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason
import java.io.IOException

internal suspend fun ContentResolver.readDocument(uri: Uri, limit: Int): ByteArray {
    if (uri.scheme != ContentResolver.SCHEME_CONTENT) throw TransferFailure(Reason.LOCAL_FILE_REQUIRED)
    // Keep ownership until both close() and the dispatch back to the caller succeed.
    var pending: ByteArray? = null
    try {
        withContext(Dispatchers.IO) {
            val stream = openInputStream(uri) ?: throw IOException()
            stream.use { input ->
                var bytes = ByteArray(minOf(16 * 1024, limit))
                var size = 0
                try {
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        if (size == bytes.size) {
                            if (size == limit) {
                                if (input.read() != -1) throw TransferFailure(Reason.FILE_SIZE_LIMIT)
                                break
                            }
                            val previous = bytes
                            bytes = previous.copyOf(minOf(limit, size * 2))
                            previous.fill(0)
                        }
                        val n = input.read(bytes, size, bytes.size - size)
                        if (n == -1) break
                        size += n
                    }
                    pending = if (size == bytes.size) bytes else bytes.copyOf(size)
                } finally {
                    if (bytes !== pending) bytes.fill(0)
                }
            }
        }
        return checkNotNull(pending).also { pending = null }
    } catch (_: IOException) {
        throw TransferFailure(Reason.FILE_READ)
    } catch (_: SecurityException) {
        throw TransferFailure(Reason.FILE_READ_DENIED)
    } finally {
        pending?.fill(0)
    }
}
