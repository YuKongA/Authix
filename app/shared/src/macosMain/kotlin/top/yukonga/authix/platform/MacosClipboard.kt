package top.yukonga.authix.platform

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import platform.AppKit.NSPasteboard
import platform.AppKit.NSPasteboardTypeString
import platform.Foundation.NSData
import top.yukonga.authix.ui.CodeClipboard

class MacosClipboard(private val scope: CoroutineScope) : CodeClipboard {
    private var changeCount: Long? = null
    private var expiry = 0L
    private var timer: Job? = null

    override fun copy(code: String) {
        val board = NSPasteboard.generalPasteboard
        board.clearContents()
        board.setString(code, forType = NSPasteboardTypeString)
        // Standard marker respected by macOS clipboard managers to exclude sensitive secrets.
        board.setData(NSData(), forType = CONCEALED_TYPE)
        changeCount = board.changeCount
        expiry = AppleStorage.elapsedMillis() + 30_000L
        timer?.cancel()
        timer = scope.launch {
            delay(30_000L)
            clearExpired()
        }
    }

    fun clearExpired() {
        val expected = changeCount ?: return
        if (AppleStorage.elapsedMillis() < expiry) return
        changeCount = null
        val board = NSPasteboard.generalPasteboard
        if (board.changeCount == expected) {
            board.clearContents()
        }
    }

    private companion object {
        const val CONCEALED_TYPE = "org.nspasteboard.ConcealedType"
    }
}
