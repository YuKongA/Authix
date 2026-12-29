@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package top.yukonga.authix.platform

import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFAllocatorDefault
import platform.CoreFoundation.kCFBooleanTrue
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import top.yukonga.authix.crypto.Crypto
import top.yukonga.authix.security.DeviceBinding
import top.yukonga.authix.security.DeviceFailure
import top.yukonga.authix.security.DeviceFailure.Problem
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.vault.DeviceKey

/**
 * Keychain-backed automatic wrapping key used only when the user skips app lock.
 * Stored as device-only (`AfterFirstUnlockThisDeviceOnly`) so it never leaves the device backup.
 */
class AppleAutomaticKey : DeviceKey {
    override suspend fun wrap(key: ByteArray, aad: ByteArray): ByteArray = withContext(Dispatchers.IO) {
        val wrappingKey = Crypto.random(32)
        try {
            storeKeychainSecret(wrappingKey)
            Crypto.seal(wrappingKey, key, aad)
        } catch (failure: DeviceFailure) {
            throw failure
        } catch (_: Exception) {
            throw DeviceFailure(Problem.UNAVAILABLE)
        } finally {
            wrappingKey.fill(0)
        }
    }

    override suspend fun unwrap(wrapped: ByteArray, aad: ByteArray): ByteArray = withContext(Dispatchers.IO) {
        val wrappingKey = loadKeychainSecret()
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

    private fun storeKeychainSecret(secret: ByteArray) {
        deleteKeychainSecret()
        val dataRef = CFBridgingRetain(secret.toNSData())
        val serviceRef = CFBridgingRetain(SERVICE)
        val accountRef = CFBridgingRetain(ACCOUNT)
        val query = CFDictionaryCreateMutable(kCFAllocatorDefault, 5, null, null)
        try {
            CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
            CFDictionarySetValue(query, kSecAttrService, serviceRef)
            CFDictionarySetValue(query, kSecAttrAccount, accountRef)
            CFDictionarySetValue(query, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
            CFDictionarySetValue(query, kSecValueData, dataRef)
            val status = SecItemAdd(query, null)
            if (status != errSecSuccess) throw DeviceFailure(Problem.UNAVAILABLE)
        } finally {
            CFBridgingRelease(query)
            CFBridgingRelease(dataRef)
            CFBridgingRelease(serviceRef)
            CFBridgingRelease(accountRef)
        }
    }

    private fun loadKeychainSecret(): ByteArray = memScoped {
        val serviceRef = CFBridgingRetain(SERVICE)
        val accountRef = CFBridgingRetain(ACCOUNT)
        val query = CFDictionaryCreateMutable(kCFAllocatorDefault, 5, null, null)
        val result = alloc<CFTypeRefVar>()
        try {
            CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
            CFDictionarySetValue(query, kSecAttrService, serviceRef)
            CFDictionarySetValue(query, kSecAttrAccount, accountRef)
            CFDictionarySetValue(query, kSecReturnData, kCFBooleanTrue)
            CFDictionarySetValue(query, kSecMatchLimit, kSecMatchLimitOne)
            val status = SecItemCopyMatching(query, result.ptr)
            if (status == errSecItemNotFound) throw DeviceFailure(Problem.INVALIDATED)
            if (status != errSecSuccess) throw DeviceFailure(Problem.UNAVAILABLE)
            val nsData = CFBridgingRelease(result.value as CFTypeRef?) as? NSData
                ?: throw DeviceFailure(Problem.INVALIDATED)
            nsData.toByteArray()
        } finally {
            CFBridgingRelease(query)
            CFBridgingRelease(serviceRef)
            CFBridgingRelease(accountRef)
        }
    }

    private fun deleteKeychainSecret() {
        val serviceRef = CFBridgingRetain(SERVICE)
        val accountRef = CFBridgingRetain(ACCOUNT)
        val query = CFDictionaryCreateMutable(kCFAllocatorDefault, 3, null, null)
        try {
            CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
            CFDictionarySetValue(query, kSecAttrService, serviceRef)
            CFDictionarySetValue(query, kSecAttrAccount, accountRef)
            SecItemDelete(query)
        } finally {
            CFBridgingRelease(query)
            CFBridgingRelease(serviceRef)
            CFBridgingRelease(accountRef)
        }
    }

    private companion object {
        const val SERVICE = "top.yukonga.authix.automatic.v1"
        const val ACCOUNT = "vault"
    }
}

class AppleDeviceUnlock : DeviceUnlock {
    override val available: Boolean = false

    override suspend fun bindingStatus(): DeviceBinding = DeviceBinding.UNAVAILABLE

    override suspend fun removeKey() = Unit

    override suspend fun wrap(key: ByteArray, aad: ByteArray): ByteArray =
        throw DeviceFailure(Problem.UNAVAILABLE)

    override suspend fun unwrap(wrapped: ByteArray, aad: ByteArray): ByteArray =
        throw DeviceFailure(Problem.UNAVAILABLE)
}
