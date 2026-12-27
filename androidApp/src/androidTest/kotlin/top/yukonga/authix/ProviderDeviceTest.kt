package top.yukonga.authix

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.crypto.Crypto
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class ProviderDeviceTest {
    @Test fun interoperatesWithJca() = runTest {
        val key = Crypto.derive("Authix 互通样本", ByteArray(16) { it.toByte() })
        assertEquals("243f79af3cbb060d533cca7fa77e4718f832b3baf80dad3799549adca0d2b661", key.toHexString())
        val data = "跨端测试".encodeToByteArray()
        val aad = "Authix/v1".encodeToByteArray()
        val sample = "000102030405060708090a0bd1a66f5a96a2263d7bebe7b85d069824f5edc26a4e6a31e0f8853774".hexToByteArray()
        assertArrayEquals(data, Crypto.open(key, sample, aad))
        val output = Crypto.seal(key, data, aad)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, output, 0, 12))
        cipher.updateAAD(aad)
        assertArrayEquals(data, cipher.doFinal(output, 12, output.size - 12))
        assertTrue(runCatching { Crypto.open(key, output, byteArrayOf()) }.exceptionOrNull() is AEADBadTagException)
        for (algorithm in Algorithm.entries) {
            val mac = Mac.getInstance("Hmac${algorithm.name}")
            mac.init(SecretKeySpec(key, mac.algorithm))
            assertArrayEquals(mac.doFinal(data), Crypto.mac(algorithm, key, data))
        }
    }
}
