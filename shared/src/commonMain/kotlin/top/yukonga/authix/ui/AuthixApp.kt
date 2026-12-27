package top.yukonga.authix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.ui.security.SecurityScreen
import top.yukonga.authix.ui.security.UnlockScreen
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AuthixApp(state: AuthixState, device: DeviceUnlock) {
    MiuixTheme {
        if (!state.visible) {
            Box(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface))
            return@MiuixTheme
        }
        when (state.page) {
            Page.LOADING, Page.CREATE, Page.LOCKED -> UnlockScreen(state, device)
            Page.SETTINGS, Page.ENABLE, Page.PASSWORD -> SecurityScreen(state, device)
        }
    }
}
