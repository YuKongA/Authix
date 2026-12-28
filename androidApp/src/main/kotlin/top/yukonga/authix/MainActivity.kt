package top.yukonga.authix

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import top.yukonga.authix.ui.Appearance
import top.yukonga.authix.security.AndroidDeviceUnlock
import top.yukonga.authix.security.AppVisibility
import top.yukonga.authix.ui.AuthixApp

class MainActivity : FragmentActivity() {
    private val model by viewModels<AppVisibility>()
    private val device = AndroidDeviceUnlock(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        val state = model.state
        val transfers = AndroidTransfers(this, model)
        setContent {
            // Observe window changes even when the app overrides the system theme.
            val configuration = LocalConfiguration.current
            val light = when (state.appearance) {
                Appearance.LIGHT -> true
                Appearance.DARK -> false
                Appearance.SYSTEM -> !configuration.isNightModeActive
            }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = light
                    isAppearanceLightNavigationBars = light
                }
            }
            AuthixApp(state, device, transfers, inMultiWindow = isInMultiWindowMode)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) model.clipboard.clearExpired()
    }

    override fun onResume() {
        super.onResume()
        model.state.resume()
    }

    override fun onPause() {
        model.state.hide()
        super.onPause()
    }

    override fun onStop() {
        if (!isChangingConfigurations) model.state.leave(devicePromptActive = device.isPromptActive)
        super.onStop()
    }

    override fun onDestroy() {
        device.cancel()
        super.onDestroy()
    }
}
