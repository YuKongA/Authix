package top.yukonga.authix

import android.app.ActivityManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import top.yukonga.authix.ui.Appearance
import top.yukonga.authix.security.AndroidDeviceUnlock
import top.yukonga.authix.security.AppVisibility
import top.yukonga.authix.ui.AuthixContent
import top.yukonga.authix.ui.AuthixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme

class MainActivity : FragmentActivity() {
    private val model by viewModels<AppVisibility>()
    private val device = AndroidDeviceUnlock(this)
    private val systemUiActive get() = model.pickerGeneration == model.state.epoch || device.isPromptActive

    private fun applyScreenshotPolicy(allow: Boolean) {
        if (allow) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(allow)
    }

    private fun applyTaskDescription(surface: Int) {
        if (Build.VERSION.SDK_INT < 33) return
        setTaskDescription(
            ActivityManager.TaskDescription.Builder()
                .setPrimaryColor(surface)
                .setBackgroundColor(surface)
                .setStatusBarColor(surface)
                .setNavigationBarColor(surface)
                .build(),
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val state = model.state
        applyScreenshotPolicy(state.allowScreenshots)
        enableEdgeToEdge()
        val transfers = AndroidTransfers(this, model)
        setContent {
            // Observe window changes even when the app overrides the system theme.
            val configuration = LocalConfiguration.current
            val light = when (state.appearance) {
                Appearance.LIGHT -> true
                Appearance.DARK -> false
                Appearance.SYSTEM -> !configuration.isNightModeActive
            }
            val allowScreenshots = state.allowScreenshots
            SideEffect {
                applyScreenshotPolicy(allowScreenshots)
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = light
                    isAppearanceLightNavigationBars = light
                }
            }
            AuthixTheme(state) {
                val surface = MiuixTheme.colorScheme.surface.toArgb()
                LaunchedEffect(surface) {
                    applyTaskDescription(surface)
                }
                AuthixContent(state, device, transfers, inMultiWindow = isInMultiWindowMode)
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // A launcher may display the live task while Android still reports RESUMED.
        model.state.windowFocusChanged(hasFocus, systemUiActive)
        if (hasFocus) model.clipboard.clearExpired()
    }

    override fun onResume() {
        super.onResume()
        model.state.resume()
    }

    override fun onPause() {
        model.state.hide(systemUi = systemUiActive)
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
