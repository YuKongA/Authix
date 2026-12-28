package top.yukonga.authix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.ui.transfer.*
import top.yukonga.authix.ui.security.SecurityScreen
import top.yukonga.authix.ui.security.UnlockScreen
import top.yukonga.authix.ui.transfer.BackupScreen
import top.yukonga.authix.ui.transfer.CameraScreen
import top.yukonga.authix.ui.transfer.ExportQrScreen
import top.yukonga.authix.ui.transfer.ImportScreen
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

internal val LocalPageBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

// A wide single-pane host still touches the screen edges. A pane inside it does not.
internal fun usesScreenCorners(inMultiWindow: Boolean, window: IntSize, host: IntSize) =
    !inMultiWindow && host == window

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
