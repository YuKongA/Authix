package top.yukonga.authix.platform

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.authix.ui.CodeClipboard

interface DesktopClipboardBridge {
    suspend fun writeText(text: String)
    suspend fun readText(): String?
}

class DesktopClipboard(private val scope: CoroutineScope) : CodeClipboard {
    @Volatile
    private var bridge: DesktopClipboardBridge? = null
    private var copiedValue: String? = null
    private var expiry = 0L
    private var timer: Job? = null

    fun attach(bridge: DesktopClipboardBridge?) {
        this.bridge = bridge
    }

    override fun copy(code: String) {
        val target = bridge
        copiedValue = code
        expiry = elapsedMillis() + 30_000L
        timer?.cancel()
        timer = scope.launch {
            if (target != null) {
                try {
                    target.writeText(code)
                } catch (_: Exception) {
                    // Ignore clipboard errors in headless or restricted desktop sessions.
                }
            }
            delay(30_000L)
            clearExpired()
        }
    }

    fun clearExpired() {
        val expected = copiedValue ?: return
        if (elapsedMillis() < expiry) return
        copiedValue = null
        val target = bridge ?: return
        scope.launch {
            try {
                if (copiedValue == null && target.readText() == expected) {
                    target.writeText("")
                }
            } catch (_: Exception) {
                // Ignore clipboard errors in headless or restricted desktop sessions.
            }
        }
    }

    private fun elapsedMillis(): Long = System.nanoTime() / 1_000_000L
}
