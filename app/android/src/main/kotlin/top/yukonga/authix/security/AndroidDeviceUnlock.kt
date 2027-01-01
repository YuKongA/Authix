package top.yukonga.authix.security

import android.app.KeyguardManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import top.yukonga.authix.R
import top.yukonga.authix.security.DeviceFailure.Problem
import javax.crypto.Cipher
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal class AndroidDeviceUnlock(private val activity: FragmentActivity) : DeviceUnlock {
    private val authenticators = BIOMETRIC_STRONG or DEVICE_CREDENTIAL
    private val binding = AndroidVaultKey { cipher, creating ->
        authenticate(cipher, activity.getString(if (creating) R.string.protect_accounts else R.string.verify_identity))
    }
    private var cancelPrompt: (() -> Unit)? = null
    val isPromptActive: Boolean get() = cancelPrompt != null
    private val secure get() = activity.getSystemService(KeyguardManager::class.java).isDeviceSecure
    override val available: Boolean
        get() = secure && BiometricManager.from(activity).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS

    fun cancel() = cancelPrompt?.invoke()

    override suspend fun removeKey() = binding.remove()

    override suspend fun bindingStatus(): DeviceBinding {
        if (!secure) return DeviceBinding.INVALIDATED
        if (!available) return DeviceBinding.UNAVAILABLE
        return try {
            binding.checkKey()
            DeviceBinding.READY
        } catch (failure: DeviceFailure) {
            if (failure.problem == Problem.INVALIDATED) DeviceBinding.INVALIDATED else DeviceBinding.UNAVAILABLE
        }
    }

    override suspend fun wrap(key: ByteArray, aad: ByteArray): ByteArray {
        if (!secure) throw DeviceFailure(Problem.NO_LOCK)
        if (!available) throw DeviceFailure(Problem.UNAVAILABLE)
        return binding.wrap(key, aad)
    }

    override suspend fun unwrap(wrapped: ByteArray, aad: ByteArray): ByteArray {
        if (!secure) throw DeviceFailure(Problem.INVALIDATED)
        if (!available) throw DeviceFailure(Problem.UNAVAILABLE)
        return binding.unwrap(wrapped, aad)
    }

    private suspend fun authenticate(cipher: Cipher, title: String) = withContext(Dispatchers.Main.immediate) {
        if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) throw DeviceFailure(Problem.CANCELLED)
        suspendCancellableCoroutine { continuation ->
            val prompt = BiometricPrompt(
                activity,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        if (!continuation.isActive) return
                        cancelPrompt = null
                        if (result.cryptoObject?.cipher === cipher) {
                            continuation.resume(Unit)
                        } else {
                            continuation.resumeWithException(DeviceFailure(Problem.UNAVAILABLE))
                        }
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        if (!continuation.isActive) return
                        cancelPrompt = null
                        val problem = when (errorCode) {
                            BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_CANCELED,
                            BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                            -> Problem.CANCELLED

                            BiometricPrompt.ERROR_LOCKOUT, BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> Problem.LOCKOUT

                            BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL -> Problem.NO_LOCK

                            else -> Problem.UNAVAILABLE
                        }
                        continuation.resumeWithException(DeviceFailure(problem))
                    }
                },
            )
            val cancel = {
                continuation.cancel()
                Unit
            }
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
