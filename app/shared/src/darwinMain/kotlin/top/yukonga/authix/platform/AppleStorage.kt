@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package top.yukonga.authix.platform

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSData
import platform.Foundation.NSDataReadingUncached
import platform.Foundation.NSDataWritingAtomic
import platform.Foundation.NSFileManager
import platform.Foundation.NSFilePosixPermissions
import platform.Foundation.NSNumber
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfURL
import platform.Foundation.writeToURL
import platform.posix.memcpy
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason

internal object AppleStorage {
    fun dataDirectory(): String {
        val manager = NSFileManager.defaultManager
        val base = manager.URLForDirectory(
            directory = NSApplicationSupportDirectory,
            inDomain = NSUserDomainMask,
            appropriateForURL = null,
            create = true,
            error = null,
        ) ?: error("Unable to locate Application Support directory")
        val dirUrl = base.URLByAppendingPathComponent("Authix", isDirectory = true)
            ?: error("Unable to resolve Authix directory")
        val path = dirUrl.path ?: error("Invalid Authix directory path")
        if (!manager.fileExistsAtPath(path)) {
            manager.createDirectoryAtURL(
                dirUrl,
                withIntermediateDirectories = true,
                attributes = mapOf(NSFilePosixPermissions to NSNumber(0x1c0)), // 0700
                error = null,
            )
        }
        dirUrl.setResourceValue(NSNumber(true), forKey = NSURLIsExcludedFromBackupKey, error = null)
        return path
    }

    fun elapsedMillis(): Long = (NSProcessInfo.processInfo.systemUptime * 1000.0).toLong()

    suspend fun readBoundedFile(url: NSURL, limit: Int): ByteArray = withContext(Dispatchers.IO) {
        val accessed = url.startAccessingSecurityScopedResource()
        try {
            val data = NSData.dataWithContentsOfURL(url, NSDataReadingUncached, null)
                ?: throw TransferFailure(Reason.FILE_READ)
            val length = data.length.toLong()
            if (length > limit.toLong()) throw TransferFailure(Reason.FILE_SIZE_LIMIT)
            currentCoroutineContext().ensureActive()
            data.toByteArray()
        } finally {
            if (accessed) url.stopAccessingSecurityScopedResource()
        }
    }

    suspend fun writeVerifiedFile(url: NSURL, data: ByteArray, encrypted: Boolean) = withContext(Dispatchers.IO) {
        val accessed = url.startAccessingSecurityScopedResource()
        var clearOnFailure = false
        try {
            val existing = NSData.dataWithContentsOfURL(url, NSDataReadingUncached, null)
            if (existing != null && existing.length > 0uL) {
                throw TransferFailure(Reason.FILE_NOT_EMPTY)
            }
            currentCoroutineContext().ensureActive()
            val nsData = data.toNSData()
            clearOnFailure = !encrypted
            val wrote = nsData.writeToURL(url, NSDataWritingAtomic, null)
            if (!wrote) {
                throw TransferFailure(if (encrypted) Reason.BACKUP_WRITE else Reason.ACCOUNT_FILE_WRITE)
            }
            currentCoroutineContext().ensureActive()
            val check = NSData.dataWithContentsOfURL(url, NSDataReadingUncached, null)
                ?: throw TransferFailure(if (encrypted) Reason.BACKUP_VERIFY else Reason.ACCOUNT_FILE_VERIFY)
            val readBack = check.toByteArray()
            try {
                if (!readBack.contentEquals(data)) {
                    throw TransferFailure(if (encrypted) Reason.BACKUP_VERIFY else Reason.ACCOUNT_FILE_VERIFY)
                }
            } finally {
                readBack.fill(0)
            }
            clearOnFailure = false
        } finally {
            if (clearOnFailure) {
                NSData().writeToURL(url, NSDataWritingAtomic, null)
            }
            if (accessed) url.stopAccessingSecurityScopedResource()
        }
    }
}

internal fun ByteArray.toNSData(): NSData {
    if (isEmpty()) return NSData()
    return usePinned { pin ->
        NSData.create(bytes = pin.addressOf(0), length = size.toULong())
    }
}

internal fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    if (size == 0) return ByteArray(0)
    val bytes = ByteArray(size)
    bytes.usePinned { pin ->
        memcpy(pin.addressOf(0), this.bytes, length)
    }
    return bytes
}
