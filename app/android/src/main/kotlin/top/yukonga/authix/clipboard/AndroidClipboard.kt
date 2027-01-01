package top.yukonga.authix.clipboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import android.os.SystemClock
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.authix.R
import top.yukonga.authix.ui.CodeClipboard
import java.util.UUID

class AndroidClipboard(private val context: Context, private val scope: CoroutineScope) : CodeClipboard {
    private val clipboard = context.getSystemService(ClipboardManager::class.java)
    private var token: String? = null
    private var expiry = 0L
    private var timer: Job? = null

    override fun copy(code: String) {
        val id = UUID.randomUUID().toString()
        val data = ClipData.newPlainText(context.getString(R.string.app_name), code)
        data.description.extras = PersistableBundle().apply {
            putBoolean("android.content.extra.IS_SENSITIVE", true)
            putString(OWNER, id)
        }
        clipboard.setPrimaryClip(data)
        token = id
        expiry = SystemClock.elapsedRealtime() + 30_000
        timer?.cancel()
        timer = scope.launch {
            delay(30_000)
            clearExpired()
        }
        if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(context, R.string.code_copied, Toast.LENGTH_SHORT).show()
    }

    // Android may deny clipboard reads in the background. Recheck when the window regains focus.
    fun clearExpired() {
        val expected = token ?: return
        if (SystemClock.elapsedRealtime() < expiry) return
        val current = clipboard.primaryClipDescription ?: return
        if (current.extras?.getString(OWNER) == expected) clipboard.clearPrimaryClip()
        token = null
    }

    private companion object {
        const val OWNER = "top.yukonga.authix.copy"
    }
}
