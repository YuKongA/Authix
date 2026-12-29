import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeUIViewController
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIApplicationWillEnterForegroundNotification
import platform.UIKit.UIApplicationWillResignActiveNotification
import platform.UIKit.UIViewController
import top.yukonga.authix.icons.AppleIconPackStorage
import top.yukonga.authix.platform.AppleAutomaticKey
import top.yukonga.authix.platform.AppleDeviceUnlock
import top.yukonga.authix.platform.ApplePreferences
import top.yukonga.authix.platform.AppleStorage
import top.yukonga.authix.platform.IosClipboard
import top.yukonga.authix.platform.IosTransfers
import top.yukonga.authix.storage.AppleVaultFile
import top.yukonga.authix.ui.AuthixApp
import top.yukonga.authix.ui.AuthixState
import top.yukonga.authix.vault.VaultStore

@OptIn(ExperimentalComposeUiApi::class)
@Suppress("unused")
fun main(): UIViewController = ComposeUIViewController(
    configure = {
        parallelRendering = true
    },
) {
    ResourceEnvironmentFix {
        val scope = rememberCoroutineScope()
        val holder = remember(scope) {
            val dataDir = AppleStorage.dataDirectory()
            val store = VaultStore(AppleVaultFile(dataDir))
            val device = AppleDeviceUnlock()
            lateinit var transfers: IosTransfers
            val state = AuthixState(
                scope = scope,
                store = store,
                elapsed = AppleStorage::elapsedMillis,
                prefs = ApplePreferences(),
                automaticKey = AppleAutomaticKey(),
                iconPackStorage = AppleIconPackStorage(dataDir),
                clipboard = IosClipboard(),
            )
            transfers = IosTransfers { state }
            state.start()
            state.resume()
            Triple(state, device, transfers) to store
        }
        val (triple, store) = holder
        val (state, device, transfers) = triple

        DisposableEffect(state) {
            val center = NSNotificationCenter.defaultCenter
            val queue = NSOperationQueue.mainQueue
            val resign = center.addObserverForName(UIApplicationWillResignActiveNotification, null, queue) { _ ->
                state.hide(systemUi = transfers.isPickerActive)
            }
            val background = center.addObserverForName(UIApplicationDidEnterBackgroundNotification, null, queue) { _ ->
                state.leave()
            }
            val foreground = center.addObserverForName(UIApplicationWillEnterForegroundNotification, null, queue) { _ ->
                state.resume()
            }
            val active = center.addObserverForName(UIApplicationDidBecomeActiveNotification, null, queue) { _ ->
                state.resume()
                state.windowFocusChanged(focused = true, systemUi = transfers.isPickerActive)
            }
            onDispose {
                center.removeObserver(resign)
                center.removeObserver(background)
                center.removeObserver(foreground)
                center.removeObserver(active)
                state.dispose()
                scope.launch(start = CoroutineStart.UNDISPATCHED) { store.lock() }
            }
        }

        AuthixApp(
            state = state,
            device = device,
            transfers = transfers,
            inMultiWindow = false,
            supportsScreenshotProtection = false,
        )
    }
}
