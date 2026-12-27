package top.yukonga.authix.security

import android.app.KeyguardManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import top.yukonga.authix.security.DeviceFailure.Problem
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal class AndroidDeviceUnlock(private val activity: FragmentActivity) : DeviceUnlock {
    private val alias = "authix.device.v1"
    private val authenticators = BIOMETRIC_STRONG or DEVICE_CREDENTIAL
    private var cancelPrompt: (() -> Unit)? = null

    fun cancel() = cancelPrompt?.invoke()

    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun generate(): SecretKey {
        val parameters = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setUserAuthenticationRequired(true)
            .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(parameters)
            generateKey()
        }
    }

    override suspend fun removeKey() = withContext(Dispatchers.IO) {
        providerOperation {
            val keys = store()
            // Android 11 may already have deleted the alias when the screen lock was removed.
            if (keys.containsAlias(alias)) keys.deleteEntry(alias)
        }
    }

    override suspend fun wrap(key: ByteArray, aad: ByteArray): ByteArray = crypt(key, aad, encrypt = true)

    override suspend fun unwrap(wrapped: ByteArray, aad: ByteArray): ByteArray = crypt(wrapped, aad, encrypt = false)

    private suspend fun crypt(input: ByteArray, aad: ByteArray, encrypt: Boolean): ByteArray {
        if (!activity.getSystemService(KeyguardManager::class.java).isDeviceSecure) {
            throw DeviceFailure(if (encrypt) Problem.NO_LOCK else Problem.INVALIDATED)
        }
        if (BiometricManager.from(activity).canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
            throw DeviceFailure(Problem.UNAVAILABLE)
        }
        return providerOperation {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            if (encrypt) {
                cipher.init(Cipher.ENCRYPT_MODE, generate())
            } else {
                val key = store().getKey(alias, null) as? SecretKey ?: throw DeviceFailure(Problem.INVALIDATED)
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, input, 0, 12))
            }
            authenticate(cipher, if (encrypt) "开启快捷解锁" else "验证身份")
            cipher.updateAAD(aad)
            if (encrypt) cipher.iv + cipher.doFinal(input) else cipher.doFinal(input, 12, input.size - 12)
        }
    }

    private inline fun <T> providerOperation(block: () -> T): T {
        try {
            return block()
        } catch (_: IOException) {
            throw DeviceFailure(Problem.UNAVAILABLE)
        } catch (_: KeyPermanentlyInvalidatedException) {
            throw DeviceFailure(Problem.INVALIDATED)
        } catch (_: GeneralSecurityException) {
            throw DeviceFailure(Problem.UNAVAILABLE)
        } catch (_: ProviderException) {
            throw DeviceFailure(Problem.UNAVAILABLE)
        }
    }

    private suspend fun authenticate(cipher: Cipher, title: String) = withContext(Dispatchers.Main.immediate) {
        if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) throw DeviceFailure(Problem.CANCELLED)
        suspendCancellableCoroutine { continuation ->
            val prompt = BiometricPrompt(activity, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (!continuation.isActive) return
                    cancelPrompt = null
                    if (result.cryptoObject?.cipher === cipher) continuation.resume(Unit)
                    else continuation.resumeWithException(DeviceFailure(Problem.UNAVAILABLE))
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (!continuation.isActive) return
                    cancelPrompt = null
                    val problem = when (errorCode) {
                        BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_CANCELED,
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON -> Problem.CANCELLED
                        BiometricPrompt.ERROR_LOCKOUT, BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> Problem.LOCKOUT
                        BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL -> Problem.NO_LOCK
                        else -> Problem.UNAVAILABLE
                    }
                    continuation.resumeWithException(DeviceFailure(problem))
                }
            })
            val cancel = { continuation.cancel(); Unit }
            cancelPrompt = cancel
            continuation.invokeOnCancellation {
                activity.mainExecutor.execute {
                    if (cancelPrompt === cancel) {
                        cancelPrompt = null
                        prompt.cancelAuthentication()
                    }
                }
            }
            val info = BiometricPrompt.PromptInfo.Builder().setTitle(title)
                .setAllowedAuthenticators(authenticators).build()
            prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
        }
    }
}
