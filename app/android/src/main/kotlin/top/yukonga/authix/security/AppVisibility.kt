package top.yukonga.authix.security

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import top.yukonga.authix.clipboard.AndroidClipboard
import top.yukonga.authix.icons.FileIconPackStorage
import top.yukonga.authix.storage.AtomicVaultFile
import top.yukonga.authix.ui.AuthixState
import top.yukonga.authix.vault.VaultStore

class AppVisibility(application: Application) : AndroidViewModel(application) {
    private val store = VaultStore(AtomicVaultFile(application.noBackupFilesDir))

    // Keep only the request generation across rotation, never a URI or an activity.
    internal var pickerGeneration: Long? = null
    internal fun takePickerRequest(): Long? = pickerGeneration.also { pickerGeneration = null }
    val clipboard = AndroidClipboard(application, viewModelScope)
    val state = AuthixState(
        scope = viewModelScope,
        store = store,
        elapsed = SystemClock::elapsedRealtime,
        prefs = AndroidPreferences(application),
        automaticKey = AndroidVaultKey(),
        iconPackStorage = FileIconPackStorage(application.noBackupFilesDir),
        clipboard = clipboard,
    )
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) state.lock()
        }
    }

    init {
        ContextCompat.registerReceiver(application, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        state.start()
    }

    override fun onCleared() {
        getApplication<Application>().unregisterReceiver(screenOff)
        state.dispose()
        // The scope is already cancelled; enter the store's non-cancellable lock immediately.
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) { store.lock() }
    }
}
