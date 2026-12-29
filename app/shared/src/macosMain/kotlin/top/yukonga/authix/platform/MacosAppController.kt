package top.yukonga.authix.platform

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import top.yukonga.authix.storage.AppleVaultFile
import top.yukonga.authix.ui.AuthixState
import top.yukonga.authix.vault.VaultStore

class MacosAppController(
    private val scope: CoroutineScope,
) {
    private val store = VaultStore(AppleVaultFile(AppleStorage.dataDirectory()))
    val clipboard = MacosClipboard(scope)
    val device = AppleDeviceUnlock()
    val state = AuthixState(
        scope = scope,
        store = store,
        elapsed = AppleStorage::elapsedMillis,
        prefs = ApplePreferences(),
        automaticKey = AppleAutomaticKey(),
        clipboard = clipboard,
    )
    val transfers = MacosTransfers { state }

    init {
        state.start()
        state.resume()
    }

    fun onActiveChanged(active: Boolean) {
        if (active) {
            state.resume()
            state.windowFocusChanged(focused = true, systemUi = transfers.isPickerActive)
            clipboard.clearExpired()
        } else {
            state.hide(systemUi = transfers.isPickerActive)
            state.leave()
        }
    }

    fun close() {
        state.dispose()
        scope.launch(start = CoroutineStart.UNDISPATCHED) { store.lock() }
    }
}
