package top.yukonga.authix.platform

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import top.yukonga.authix.icons.FileIconPackStorage
import top.yukonga.authix.storage.AtomicVaultFile
import top.yukonga.authix.ui.AuthixState
import top.yukonga.authix.vault.VaultStore

class DesktopAppController(
    private val scope: CoroutineScope,
    filePicker: () -> DesktopFilePicker? = { null },
) {
    private val dataDir = DesktopStorage.dataDirectory()
    private val store = VaultStore(AtomicVaultFile(dataDir))
    val clipboard = DesktopClipboard(scope)
    val device = DesktopDeviceUnlock()
    val state = AuthixState(
        scope = scope,
        store = store,
        elapsed = { System.nanoTime() / 1_000_000L },
        prefs = DesktopPreferences(),
        automaticKey = DesktopAutomaticKey(dataDir),
        iconPackStorage = FileIconPackStorage(dataDir),
        clipboard = clipboard,
    )
    val transfers = DesktopTransfers(scope, { state }, filePicker)

    init {
        state.start()
        state.resume()
    }

    fun onWindowFocusChanged(focused: Boolean) {
        state.windowFocusChanged(focused, systemUi = transfers.isPickerActive)
        if (focused) clipboard.clearExpired()
    }

    fun onWindowMinimized() {
        state.hide(systemUi = false)
        state.leave()
    }

    fun onWindowRestored() {
        state.resume()
    }

    fun close() {
        state.dispose()
        scope.launch(start = CoroutineStart.UNDISPATCHED) { store.lock() }
    }
}
