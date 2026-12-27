package top.yukonga.authix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.ThemeController
import androidx.compose.ui.Modifier
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.ui.transfer.*
import top.yukonga.authix.ui.security.SecurityScreen
import top.yukonga.authix.ui.security.UnlockScreen
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AuthixApp(state: AuthixState, device: DeviceUnlock, transfers: TransferHost) {
    val controller = remember(state.appearance) {
        ThemeController(when (state.appearance) {
            Appearance.SYSTEM -> ColorSchemeMode.System
            Appearance.LIGHT -> ColorSchemeMode.Light
            Appearance.DARK -> ColorSchemeMode.Dark
        })
    }
    MiuixTheme(controller = controller) {
        if (!state.visible) {
            Box(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface))
            return@MiuixTheme
        }
        when (state.page) {
            Page.LOADING, Page.CREATE, Page.LOCKED -> UnlockScreen(state, device, transfers)
            Page.RESTORE, Page.NEW_MASTER, Page.BACKUP_START, Page.BACKUP_AUTH,
            Page.BACKUP_PASSWORD, Page.BACKUP_DONE -> BackupScreen(state, device, transfers)
            Page.HOME -> AccountsScreen(state, transfers)
            Page.CAMERA -> CameraScreen(state, transfers)
            Page.IMPORT -> ImportScreen(state)
            Page.QR_AUTH, Page.QR -> ExportQrScreen(state, device, transfers)
            Page.EDIT -> AccountEditor(state)
            Page.REORDER -> ReorderScreen(state)
            Page.SETTINGS, Page.ENABLE, Page.PASSWORD -> SecurityScreen(state, device, transfers)
        }
    }
}
