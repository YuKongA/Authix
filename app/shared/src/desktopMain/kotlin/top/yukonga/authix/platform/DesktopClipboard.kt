package top.yukonga.authix.platform

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.authix.ui.CodeClipboard
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection

class DesktopClipboard(private val scope: CoroutineScope) : CodeClipboard {
    private var copiedValue: String? = null
    private var expiry = 0L
    private var timer: Job? = null

    override fun copy(code: String) {
        try {
            val clipboard = Toolkit.getDefaultToolkit().systemClipboard
            clipboard.setContents(StringSelection(code), null)
        } catch (_: Exception) {
            // Ignore clipboard errors in headless or restricted desktop sessions.
        }
        copiedValue = code
        expiry = elapsedMillis() + 30_000L
        timer?.cancel()
        timer = scope.launch {
            delay(30_000L)
            clearExpired()
        }
    }

    fun clearExpired() {
        val expected = copiedValue ?: return
        if (elapsedMillis() < expiry) return
        copiedValue = null
        try {
            val clipboard = Toolkit.getDefaultToolkit().systemClipboard
            if (clipboard.isDataFlavorAvailable(DataFlavor.stringFlavor)) {
                val current = clipboard.getData(DataFlavor.stringFlavor) as? String
                if (current == expected) {
                    clipboard.setContents(StringSelection(""), null)
                }
            }
        } catch (_: Exception) {
            // Ignore clipboard errors in headless or restricted desktop sessions.
        }
    }

    private fun elapsedMillis(): Long = System.nanoTime() / 1_000_000L
}
