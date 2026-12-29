package top.yukonga.authix.platform

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.authix.crypto.Crypto
import top.yukonga.authix.security.DeviceBinding
import top.yukonga.authix.security.DeviceFailure
import top.yukonga.authix.security.DeviceFailure.Problem
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.vault.DeviceKey
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/**
 * Local owner-only key used exclusively when the user opts out of app lock (automatic mode).
 * Password-protected vaults never use this key.
 */
class DesktopAutomaticKey(private val directory: File = DesktopStorage.dataDirectory()) : DeviceKey {
    private val keyFile = File(directory, "automatic.key")
    private val stagedFile = File(directory, "automatic.key.tmp")

    override suspend fun wrap(key: ByteArray, aad: ByteArray): ByteArray = withContext(Dispatchers.IO) {
        val wrappingKey = Crypto.random(32)
        try {
            persistKey(wrappingKey)
            Crypto.seal(wrappingKey, key, aad)
        } catch (_: Exception) {
            throw DeviceFailure(Problem.UNAVAILABLE)
        } finally {
            wrappingKey.fill(0)
        }
    }

    override suspend fun unwrap(wrapped: ByteArray, aad: ByteArray): ByteArray = withContext(Dispatchers.IO) {
        if (!keyFile.isFile) throw DeviceFailure(Problem.INVALIDATED)
        val wrappingKey = try {
            Files.readAllBytes(keyFile.toPath())
        } catch (_: Exception) {
            throw DeviceFailure(Problem.UNAVAILABLE)
        }
        try {
            if (wrappingKey.size != 32) throw DeviceFailure(Problem.INVALIDATED)
            Crypto.open(wrappingKey, wrapped, aad)
        } catch (failure: DeviceFailure) {
            throw failure
        } catch (_: Exception) {
            throw DeviceFailure(Problem.UNAVAILABLE)
        } finally {
            wrappingKey.fill(0)
        }
    }

    private fun persistKey(secret: ByteArray) {
        directory.mkdirs()
        FileOutputStream(stagedFile).use { out ->
            DesktopStorage.restrictFile(stagedFile)
            out.write(secret)
            out.fd.sync()
        }
        Files.move(stagedFile.toPath(), keyFile.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    }
}

class DesktopDeviceUnlock : DeviceUnlock {
    override val available: Boolean = false

    override suspend fun bindingStatus(): DeviceBinding = DeviceBinding.UNAVAILABLE

    override suspend fun removeKey() = Unit

    override suspend fun wrap(key: ByteArray, aad: ByteArray): ByteArray =
        throw DeviceFailure(Problem.UNAVAILABLE)

    override suspend fun unwrap(wrapped: ByteArray, aad: ByteArray): ByteArray =
        throw DeviceFailure(Problem.UNAVAILABLE)
}
