package top.yukonga.authix.storage

import android.content.ContentResolver
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.authix.transfer.TransferFailure
import java.io.ByteArrayOutputStream
import java.io.IOException

internal suspend fun ContentResolver.readDocument(uri: Uri, limit: Int): ByteArray = withContext(Dispatchers.IO) {
    if (uri.scheme != ContentResolver.SCHEME_CONTENT) throw TransferFailure("请选择本地文件。")
    try {
        val stream = openInputStream(uri) ?: throw IOException()
        stream.use { input ->
            val result = ByteArrayOutputStream()
            val chunk = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(chunk)
                if (n == -1) break
                if (result.size() + n > limit) throw TransferFailure("文件过大，请检查所选文件。")
                result.write(chunk, 0, n)
            }
            result.toByteArray()
        }
    } catch (_: IOException) {
        throw TransferFailure("读取失败，请确认文件仍在本机。")
    } catch (_: SecurityException) {
        throw TransferFailure("无法访问此文件，请重新选择。")
    }
}
