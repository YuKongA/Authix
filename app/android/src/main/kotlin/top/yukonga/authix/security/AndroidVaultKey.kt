package top.yukonga.authix.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.authix.security.DeviceFailure.Problem
import top.yukonga.authix.vault.DeviceKey
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Separate aliases prevent the automatic key from ever unwrapping a screen-lock envelope. */
internal class AndroidVaultKey(
    private val authenticate: (suspend (Cipher, Boolean) -> Unit)? = null,
) : DeviceKey {
    private val alias = if (authenticate == null) "authix.automatic.v1" else "authix.device.v1"
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun generate(): SecretKey {
        val parameters = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        if (authenticate != null) {
            parameters.setUserAuthenticationRequired(true)
                .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
        }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(parameters.build())
            generateKey()
        }
    }

    suspend fun remove() = withContext(Dispatchers.IO) {
        providerOperation {
            val keys = store()
            if (keys.containsAlias(alias)) keys.deleteEntry(alias)
        }
    }

    private fun existingKey() = store().getKey(alias, null) as? SecretKey ?: throw DeviceFailure(Problem.INVALIDATED)

    // Keystore reports permanent invalidation at init, before any authentication or data operation.
    suspend fun checkKey() = withContext(Dispatchers.IO) {
        providerOperation { Cipher.getInstance("AES/GCM/NoPadding").init(Cipher.ENCRYPT_MODE, existingKey()) }
    }

    override suspend fun wrap(key: ByteArray, aad: ByteArray): ByteArray = providerOperation {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val candidate = generate()
        var wrapped = false
        try {
            cipher.init(Cipher.ENCRYPT_MODE, candidate)
            authenticate?.invoke(cipher, true)
            cipher.updateAAD(aad)
            val result = cipher.iv + cipher.doFinal(key)
            wrapped = true
            result
        } finally {
            // A cancelled rebind must not leave a new, unbound key looking usable.
            if (!wrapped) store().deleteEntry(alias)
        }
    }

    override suspend fun unwrap(wrapped: ByteArray, aad: ByteArray): ByteArray = providerOperation {
        val secret = existingKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128, wrapped, 0, 12))
        authenticate?.invoke(cipher, false)
        cipher.updateAAD(aad)
        cipher.doFinal(wrapped, 12, wrapped.size - 12)
    }

    private inline fun <T> providerOperation(block: () -> T): T {
        try {
            return block()
        } catch (_: KeyPermanentlyInvalidatedException) {
            throw DeviceFailure(Problem.INVALIDATED)
        } catch (_: IOException) {
            throw DeviceFailure(Problem.UNAVAILABLE)
        } catch (_: GeneralSecurityException) {
            throw DeviceFailure(Problem.UNAVAILABLE)
        } catch (_: ProviderException) {
            throw DeviceFailure(Problem.UNAVAILABLE)
        }
    }
}
