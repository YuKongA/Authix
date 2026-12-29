@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package top.yukonga.authix.storage

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import platform.windows.CREATE_ALWAYS
import platform.windows.CRITICAL_SECTION
import platform.windows.CloseHandle
import platform.windows.CreateFileW
import platform.windows.DWORDVar
import platform.windows.DeleteFileW
import platform.windows.ERROR_FILE_NOT_FOUND
import platform.windows.ERROR_PATH_NOT_FOUND
import platform.windows.EnterCriticalSection
import platform.windows.FILE_ATTRIBUTE_DIRECTORY
import platform.windows.FILE_ATTRIBUTE_NORMAL
import platform.windows.FILE_ATTRIBUTE_REPARSE_POINT
import platform.windows.FILE_SHARE_READ
import platform.windows.FlushFileBuffers
import platform.windows.GENERIC_READ
import platform.windows.GENERIC_WRITE
import platform.windows.GetFileAttributesW
import platform.windows.GetFileSizeEx
import platform.windows.GetLastError
import platform.windows.INVALID_FILE_ATTRIBUTES
import platform.windows.INVALID_HANDLE_VALUE
import platform.windows.InitializeCriticalSection
import platform.windows.LARGE_INTEGER
import platform.windows.LeaveCriticalSection
import platform.windows.MOVEFILE_REPLACE_EXISTING
import platform.windows.MOVEFILE_WRITE_THROUGH
import platform.windows.MoveFileExW
import platform.windows.OPEN_EXISTING
import platform.windows.ReadFile
import platform.windows.WriteFile
import top.yukonga.authix.vault.VaultFile

/** Atomic vault snapshot file for Windows Native (`mingwX64`). */
class WindowsVaultFile(private val directory: String) : VaultFile {
    private val target = "$directory\\authix.vault"
    private val staged = "$directory\\authix.vault.new"

    override fun read(): ByteArray? = withLock {
        readLocked()
    }

    override suspend fun replace(expected: ByteArray?, replacement: ByteArray): Boolean {
        val context = currentCoroutineContext()
        return withLock {
            context.ensureActive()
            if (!readLocked().contentEquals(expected)) return@withLock false
            DeleteFileW(staged)
            var committed = false
            try {
                val handle = CreateFileW(
                    staged,
                    GENERIC_WRITE.toUInt(),
                    0u,
                    null,
                    CREATE_ALWAYS.toUInt(),
                    FILE_ATTRIBUTE_NORMAL.toUInt(),
                    null,
                )
                if (handle == INVALID_HANDLE_VALUE) throw IllegalStateException("Failed to open staged vault file")
                try {
                    if (replacement.isNotEmpty()) {
                        memScoped {
                            val written = alloc<DWORDVar>()
                            replacement.usePinned { pin ->
                                var offset = 0
                                while (offset < replacement.size) {
                                    val ok = WriteFile(
                                        handle,
                                        pin.addressOf(offset),
                                        (replacement.size - offset).toUInt(),
                                        written.ptr,
                                        null,
                                    )
                                    if (ok == 0 || written.value == 0u) throw IllegalStateException("Failed to write vault file")
                                    offset += written.value.toInt()
                                }
                            }
                        }
                    }
                    if (FlushFileBuffers(handle) == 0) throw IllegalStateException("Failed to flush vault file")
                } finally {
                    CloseHandle(handle)
                }
                context.ensureActive()
                val flags = (MOVEFILE_REPLACE_EXISTING or MOVEFILE_WRITE_THROUGH).toUInt()
                if (MoveFileExW(staged, target, flags) == 0) {
                    throw IllegalStateException("Failed to commit vault file")
                }
                committed = true
                true
            } finally {
                if (!committed) DeleteFileW(staged)
            }
        }
    }

    private fun readLocked(): ByteArray? = memScoped {
        val attrs = GetFileAttributesW(target)
        if (attrs == INVALID_FILE_ATTRIBUTES) {
            val err = GetLastError().toInt()
            if (err == ERROR_FILE_NOT_FOUND || err == ERROR_PATH_NOT_FOUND) return null
            throw IllegalStateException("Failed to stat vault file")
        }
        val forbidden = (FILE_ATTRIBUTE_DIRECTORY or FILE_ATTRIBUTE_REPARSE_POINT).toUInt()
        if (attrs and forbidden != 0u) throw IllegalStateException("Vault path is not a regular file")
        val handle = CreateFileW(
            target,
            GENERIC_READ,
            FILE_SHARE_READ.toUInt(),
            null,
            OPEN_EXISTING.toUInt(),
            FILE_ATTRIBUTE_NORMAL.toUInt(),
            null,
        )
        if (handle == INVALID_HANDLE_VALUE) throw IllegalStateException("Failed to open vault file")
        try {
            val sizeInfo = alloc<LARGE_INTEGER>()
            if (GetFileSizeEx(handle, sizeInfo.ptr) == 0) throw IllegalStateException("Failed to query vault file size")
            val size = sizeInfo.QuadPart
            if (size !in 0L..VaultFile.MAX_BYTES.toLong()) throw IllegalStateException("Vault file size out of range")
            val bytes = ByteArray(size.toInt())
            if (bytes.isNotEmpty()) {
                val readCount = alloc<DWORDVar>()
                bytes.usePinned { pin ->
                    var offset = 0
                    while (offset < bytes.size) {
                        val ok = ReadFile(
                            handle,
                            pin.addressOf(offset),
                            (bytes.size - offset).toUInt(),
                            readCount.ptr,
                            null,
                        )
                        if (ok == 0 || readCount.value == 0u) throw IllegalStateException("Unexpected EOF while reading vault file")
                        offset += readCount.value.toInt()
                    }
                }
            }
            bytes
        } finally {
            CloseHandle(handle)
        }
    }

    private inline fun <T> withLock(block: () -> T): T {
        EnterCriticalSection(writerLock.ptr)
        try {
            return block()
        } finally {
            LeaveCriticalSection(writerLock.ptr)
        }
    }

    private companion object {
        val writerLock: CRITICAL_SECTION = nativeHeap.alloc<CRITICAL_SECTION>().also {
            InitializeCriticalSection(it.ptr)
        }
    }
}
