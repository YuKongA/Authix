package top.yukonga.authix.crypto

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse

class ProviderTest {
    @Test fun authenticatedEncryption() = runTest {
        val key = Crypto.derive("Authix 互通样本", ByteArray(16) { it.toByte() })
        assertEquals("243f79af3cbb060d533cca7fa77e4718f832b3baf80dad3799549adca0d2b661", key.toHexString())
        val data = "跨端测试".encodeToByteArray()
        val aad = "Authix/v1".encodeToByteArray()
        val sample = "000102030405060708090a0bd1a66f5a96a2263d7bebe7b85d069824f5edc26a4e6a31e0f8853774".hexToByteArray()
        assertContentEquals(data, Crypto.open(key, sample, aad))
        val sealed = Crypto.seal(key, data, aad)
        assertFalse(sealed.contentEquals(Crypto.seal(key, data, aad)))
        assertEquals(data.size + Crypto.OVERHEAD, sealed.size)
        assertContentEquals(data, Crypto.open(key, sealed, aad))
        assertFails { Crypto.open(key, sealed, byteArrayOf()) }
    }

    @Test fun hmac() = runTest {
        val tags = listOf(
            "412daee9676db16b182144efb74a71f849df89f4",
            "efeaf4e95e2a5e8ba8dd0a65d54c8d3220afff8b4fb7c6f110ef06a44d7e9458",
            "00669a9658d9f5fe6e9f755bf6cdc5d8c79f108c2e9a72539aec76c4dc6e210cb21cade0153b6661f3fcad6bb4b2467cce3f1c8916786a60ab8008279879c88d",
        )
        Algorithm.entries.forEachIndexed { i, algorithm ->
            assertEquals(tags[i], Crypto.mac(algorithm, "Authix".encodeToByteArray(), "1234".encodeToByteArray()).toHexString())
        }
    }
}
