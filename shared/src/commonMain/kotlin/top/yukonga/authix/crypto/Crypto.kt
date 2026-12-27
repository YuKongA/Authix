package top.yukonga.authix.crypto

import dev.whyoleg.cryptography.BinarySize.Companion.bits
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.DelicateCryptographyApi
import dev.whyoleg.cryptography.algorithms.AES
import dev.whyoleg.cryptography.algorithms.HMAC
import dev.whyoleg.cryptography.algorithms.PBKDF2
import dev.whyoleg.cryptography.algorithms.SHA1
import dev.whyoleg.cryptography.algorithms.SHA256
import dev.whyoleg.cryptography.algorithms.SHA512
import dev.whyoleg.cryptography.random.CryptographyRandom

enum class Algorithm { SHA1, SHA256, SHA512 }

object Crypto {
    const val ITERATIONS = 600_000
    const val OVERHEAD = 12 + 16 // IV followed by ciphertext and tag
    private val provider get() = CryptographyProvider.Default

    fun random(size: Int): ByteArray = CryptographyRandom.nextBytes(size)

    suspend fun derive(password: String, salt: ByteArray): ByteArray {
        require(salt.size == 16 && password.isNotEmpty())
        val input = password.encodeToByteArray(throwOnInvalidSequence = true)
        return try {
            provider.get(PBKDF2).secretDerivation(SHA256, ITERATIONS, 256.bits, salt)
                .deriveSecretToByteArray(input)
        } finally {
            input.fill(0)
        }
    }

    private suspend fun cipher(key: ByteArray) = provider.get(AES.GCM).keyDecoder()
        .decodeFromByteArray(AES.Key.Format.RAW, key).cipher()

    suspend fun seal(key: ByteArray, data: ByteArray, aad: ByteArray): ByteArray =
        cipher(key).encrypt(data, aad)

    suspend fun open(key: ByteArray, data: ByteArray, aad: ByteArray): ByteArray =
        cipher(key).decrypt(data, aad)

    // SHA-1 is used solely for interoperability with existing TOTP issuers.
    @OptIn(DelicateCryptographyApi::class)
    suspend fun mac(algorithm: Algorithm, key: ByteArray, data: ByteArray): ByteArray {
        val digest = when (algorithm) {
            Algorithm.SHA1 -> SHA1
            Algorithm.SHA256 -> SHA256
            Algorithm.SHA512 -> SHA512
        }
        return provider.get(HMAC).keyDecoder(digest).decodeFromByteArray(HMAC.Key.Format.RAW, key)
            .signatureGenerator().generateSignature(data)
    }
}
