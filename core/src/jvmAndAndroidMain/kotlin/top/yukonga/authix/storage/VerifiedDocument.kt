package top.yukonga.authix.storage

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

suspend fun readBoundedDocument(limit: Int, open: () -> InputStream?): ByteArray {
    // Keep ownership until both close() and the dispatch back to the caller succeed.
    var pending: ByteArray? = null
    try {
        withContext(Dispatchers.IO) {
            val stream = open() ?: throw IOException()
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

/** Only a document that was empty before this write is eligible for cleanup. */
suspend fun writeVerifiedDocument(
    data: ByteArray,
    encrypted: Boolean,
    read: () -> InputStream?,
    write: (String) -> OutputStream?,
) {
    val context = currentCoroutineContext()
    var clearOnFailure = false
    try {
        val empty = read()?.use { it.read() == -1 } ?: throw IOException()
        if (!empty) throw TransferFailure(Reason.FILE_NOT_EMPTY)
        context.ensureActive()
        val stream = write("w") ?: throw IOException()
        clearOnFailure = !encrypted
        stream.use { output ->
            var offset = 0
            while (offset < data.size) {
                context.ensureActive()
                val size = minOf(16 * 1024, data.size - offset)
                output.write(data, offset, size)
                offset += size
            }
        }
        context.ensureActive()
        val failure = if (encrypted) Reason.BACKUP_VERIFY else Reason.ACCOUNT_FILE_VERIFY
        val check = read() ?: throw TransferFailure(failure)
        check.use { input ->
            val buffer = ByteArray(minOf(data.size, 16 * 1024))
            try {
                var offset = 0
                while (offset < data.size) {
                    context.ensureActive()
                    val n = input.read(buffer)
                    if (n <= 0 || n > data.size - offset) throw TransferFailure(failure)
                    for (i in 0 until n) if (buffer[i] != data[offset + i]) throw TransferFailure(failure)
                    offset += n
                }
                if (input.read() != -1) throw TransferFailure(failure)
            } finally {
                buffer.fill(0)
            }
        }
        context.ensureActive()
        clearOnFailure = false
    } catch (_: IOException) {
        throw TransferFailure(if (encrypted) Reason.BACKUP_WRITE else Reason.ACCOUNT_FILE_WRITE)
    } catch (_: SecurityException) {
        throw TransferFailure(if (clearOnFailure) Reason.ACCOUNT_FILE_WRITE else Reason.FILE_WRITE_DENIED)
    } finally {
        // The original error must survive a provider refusing truncation. No suspension here:
        // an automatic lock cancels the job, but a partial plaintext file still needs clearing.
        if (clearOnFailure) {
            try {
                write("wt")?.close()
            } catch (_: IOException) {
                // The document provider may have gone offline.
            } catch (_: SecurityException) {
                // The write grant may have been revoked.
            } catch (_: IllegalArgumentException) {
                // Some providers do not accept truncate mode.
            } catch (_: UnsupportedOperationException) {
                // The provider does not support truncation.
            }
        }
    }
}
