package top.yukonga.authix.storage

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import top.yukonga.authix.vault.VaultFile
import java.io.DataInputStream
import java.io.File
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.attribute.BasicFileAttributes

/** [directory] is the app's noBackupFilesDir. A staged file is never a recovery source. */
class AtomicVaultFile internal constructor(
    private val directory: File,
    private val sync: (FileDescriptor) -> Unit,
    private val write: (FileOutputStream, ByteArray) -> Unit = FileOutputStream::write,
) : VaultFile {
    constructor(directory: File) : this(directory, FileDescriptor::sync)

    private val target = File(directory, "authix.vault").toPath()
    private val staged = File(directory, "authix.vault.new")

    override fun read(): ByteArray? = synchronized(writer) {
        val attributes = try {
            Files.readAttributes(target, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
        } catch (missing: NoSuchFileException) {
            if (!directory.isDirectory) throw missing
            return@synchronized null
        }
        val size = attributes.size()
        if (!attributes.isRegularFile || size !in 0L..VaultFile.MAX_BYTES.toLong()) throw IOException()
        DataInputStream(Files.newInputStream(target)).use { input ->
            val bytes = ByteArray(size.toInt())
            input.readFully(bytes)
            if (input.read() != -1) throw IOException()
            bytes
        }
    }

    override suspend fun replace(expected: ByteArray?, replacement: ByteArray): Boolean {
        val context = currentCoroutineContext()
        return synchronized(writer) {
            context.ensureActive()
            if (!read().contentEquals(expected)) return@synchronized false
            Files.deleteIfExists(staged.toPath())
            var committed = false
            try {
                FileOutputStream(staged).use { output ->
                    write(output, replacement)
                    sync(output.fd)
                }
                context.ensureActive()
                Files.move(staged.toPath(), target, ATOMIC_MOVE)
                committed = true
                true
            } finally {
                if (!committed) staged.delete()
            }
        }
    }

    // Activity recreation can briefly leave two stores in this process. Keep
    // compare-and-replace indivisible even across separate adapter instances.
    private companion object {
        val writer = Any()
    }
}
