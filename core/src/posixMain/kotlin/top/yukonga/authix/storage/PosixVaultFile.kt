@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package top.yukonga.authix.storage

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import platform.posix.ENOENT
import platform.posix.O_CREAT
import platform.posix.O_RDONLY
import platform.posix.O_TRUNC
import platform.posix.O_WRONLY
import platform.posix.S_IFMT
import platform.posix.S_IFREG
import platform.posix.close
import platform.posix.errno
import platform.posix.fsync
import platform.posix.lstat
import platform.posix.open
import platform.posix.pthread_mutex_init
import platform.posix.pthread_mutex_lock
import platform.posix.pthread_mutex_t
import platform.posix.pthread_mutex_unlock
import platform.posix.read as posixRead
import platform.posix.rename
import platform.posix.stat
import platform.posix.unlink
import platform.posix.write as posixWrite
import top.yukonga.authix.vault.VaultFile

/** Atomic owner-only vault snapshot file for POSIX native targets (Linux, iOS, macOS). */
class PosixVaultFile(private val directory: String) : VaultFile {
    private val target = "$directory/authix.vault"
    private val staged = "$directory/authix.vault.new"

    override fun read(): ByteArray? = withLock {
        readLocked()
    }

    override suspend fun replace(expected: ByteArray?, replacement: ByteArray): Boolean {
        val context = currentCoroutineContext()
        return withLock {
            context.ensureActive()
            if (!readLocked().contentEquals(expected)) return@withLock false
            unlink(staged)
            var committed = false
            try {
                val fd = open(staged, O_WRONLY or O_CREAT or O_TRUNC, 0x180) // 0600
                if (fd < 0) throw IllegalStateException("Failed to open staged vault file")
                try {
                    if (replacement.isNotEmpty()) {
                        replacement.usePinned { pin ->
                            var offset = 0
                            while (offset < replacement.size) {
                                val written = posixWrite(fd, pin.addressOf(offset), (replacement.size - offset).toULong())
                                if (written <= 0L) throw IllegalStateException("Failed to write vault file")
                                offset += written.toInt()
                            }
                        }
                    }
                    if (fsync(fd) != 0) throw IllegalStateException("Failed to sync vault file")
                } finally {
                    close(fd)
                }
                context.ensureActive()
                if (rename(staged, target) != 0) throw IllegalStateException("Failed to commit vault file")
                committed = true
                true
            } finally {
                if (!committed) unlink(staged)
            }
        }
    }

    private fun readLocked(): ByteArray? = memScoped {
        val st = alloc<stat>()
        if (lstat(target, st.ptr) != 0) {
            if (errno == ENOENT) return null
            throw IllegalStateException("Failed to stat vault file")
        }
        val mode = st.st_mode.toInt() and S_IFMT
        if (mode != S_IFREG) throw IllegalStateException("Vault path is not a regular file")
        val size = st.st_size
        if (size !in 0L..VaultFile.MAX_BYTES.toLong()) throw IllegalStateException("Vault file size out of range")
        val fd = open(target, O_RDONLY)
        if (fd < 0) throw IllegalStateException("Failed to open vault file")
        try {
            val bytes = ByteArray(size.toInt())
            if (bytes.isNotEmpty()) {
                bytes.usePinned { pin ->
                    var offset = 0
                    while (offset < bytes.size) {
                        val n = posixRead(fd, pin.addressOf(offset), (bytes.size - offset).toULong())
                        if (n <= 0L) throw IllegalStateException("Unexpected EOF while reading vault file")
                        offset += n.toInt()
                    }
                }
            }
            bytes
        } finally {
            close(fd)
        }
    }

    private inline fun <T> withLock(block: () -> T): T {
        pthread_mutex_lock(writerLock.ptr)
        try {
            return block()
        } finally {
            pthread_mutex_unlock(writerLock.ptr)
        }
    }

    private companion object {
        val writerLock: pthread_mutex_t = nativeHeap.alloc<pthread_mutex_t>().also {
            pthread_mutex_init(it.ptr, null)
        }
    }
}
