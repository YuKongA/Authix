package top.yukonga.authix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.MutableWindowInsets
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.onConsumedWindowInsetsChanged
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.ui.security.ProtectionScreen
import top.yukonga.authix.ui.security.SecurityScreen
import top.yukonga.authix.ui.security.SystemGate
import top.yukonga.authix.ui.security.UnlockScreen
import top.yukonga.authix.ui.transfer.AccountExportScreen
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
internal val LocalScreenshotProtectionSupported = staticCompositionLocalOf { true }

// A wide single-pane host still touches the screen edges. A pane inside it does not.
internal fun usesScreenCorners(inMultiWindow: Boolean, window: IntSize, host: IntSize) =
    !inMultiWindow && host == window

@Composable
fun AuthixTheme(
    state: AuthixState,
    systemIsDark: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val controller = remember(state.appearance, systemIsDark) {
        ThemeController(
            colorSchemeMode = when (state.appearance) {
                Appearance.SYSTEM -> ColorSchemeMode.System
                Appearance.LIGHT -> ColorSchemeMode.Light
                Appearance.DARK -> ColorSchemeMode.Dark
            },
            isDark = systemIsDark,
        )
    }
    CompositionLocalProvider(LocalSquircleEnabled provides state.smoothCorners) {
        MiuixTheme(controller = controller, content = content)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AuthixApp(
    state: AuthixState,
    device: DeviceUnlock,
    transfers: TransferHost,
    inMultiWindow: Boolean = false,
    systemIsDark: Boolean? = null,
    supportsScreenshotProtection: Boolean = true,
) {
    AuthixTheme(state, systemIsDark) {
        AuthixContent(state, device, transfers, inMultiWindow, supportsScreenshotProtection)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AuthixContent(
    state: AuthixState,
    device: DeviceUnlock,
    transfers: TransferHost,
    inMultiWindow: Boolean = false,
    supportsScreenshotProtection: Boolean = true,
) {
    CompositionLocalProvider(LocalScreenshotProtectionSupported provides supportsScreenshotProtection) {
        if (state.display == AppDisplay.HIDDEN) {
            Box(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface))
            return@CompositionLocalProvider
        }
        val page = state.page
        val interactive = state.display == AppDisplay.FOREGROUND
        // Only these pages have safe content to keep behind a system window.
        if (!interactive && page != Page.HOME && page != Page.ICON_PACKS &&
            page != Page.BACKUP_START && page != Page.EXPORT_START
        ) {
            SystemGate(locked = page == Page.LOCKED)
            return@CompositionLocalProvider
        }
        // A security boundary discards the previous composition, including recorded layers,
        // popups and any route animating out. No transition can reveal the previous vault.
        key(state.navigation.backStack.first(), state.epoch) {
            if (interactive && (page == Page.LOCKED || state.onSettings)) {
                LaunchedEffect(device, page, state.protection) { state.checkDevice(device) }
            }
            val scene = if (state.blur && isRuntimeShaderSupported()) rememberLayerBackdrop() else null
            CompositionLocalProvider(LocalPageBackdrop provides scene) {
                val safe = safeInsets()
                val consumed = remember { MutableWindowInsets() }
                val direction = LocalLayoutDirection.current
                Scaffold(containerColor = Color.Transparent, contentWindowInsets = WindowInsets(0)) { _ ->
                    BoxWithConstraints(Modifier.fillMaxSize().onConsumedWindowInsetsChanged { consumed.insets = it }) {
                        val margins = remember(safe, consumed) { safe.exclude(consumed) }.asPaddingValues()
                        val usable = maxWidth - margins.calculateLeftPadding(direction) - margins.calculateRightPadding(direction)
                        val adaptive = adaptiveLayout(maxWidth, maxHeight, usable)
                        val window = LocalWindowInfo.current.containerSize
                        val host = IntSize(constraints.maxWidth, constraints.maxHeight)
                        val fullScreen = usesScreenCorners(inMultiWindow, window, host)
                        val radius = if (fullScreen) rememberNavSystemCornerRadius() else 0.dp
                        val bounds = if (host == window) Modifier else Modifier.clipToBounds()
                        val capture = if (scene == null) Modifier else Modifier.layerBackdrop(scene)
                        CompositionLocalProvider(LocalAdaptiveLayout provides adaptive) {
                            NavDisplay(
                                state.navigation,
                                modifier = Modifier.fillMaxSize().then(bounds).then(capture),
                                onBack = state::back,
                                effects = remember(radius) { NavDisplayEffects(cornerClipRadius = radius) },
                            ) {
                                entry<Page> { route ->
                                    // A transitioning entry can still contain the previous vault page.
                                    val current = state.page == route
                                    if (interactive || current) {
                                        val interaction = if (interactive && current) Modifier else coveredPage
                                        Box(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface).then(interaction)) {
                                            Destination(route, state, device, transfers)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Destination(page: Page, state: AuthixState, device: DeviceUnlock, transfers: TransferHost) {
    // Both entries can be composed during predictive back. Use the entry's identity, not the stack top.
    when (page) {
        Page.LOADING, Page.CREATE, Page.LOCKED -> UnlockScreen(page, state, device, transfers)
        Page.RESTORE_SETUP, Page.LOCK_SETUP -> ProtectionScreen(page, state, device)
        Page.RESTORE, Page.BACKUP_START, Page.BACKUP_AUTH,
        Page.BACKUP_PASSWORD, Page.BACKUP_DONE -> BackupScreen(page, state, device, transfers)
        Page.EXPORT_START, Page.EXPORT_AUTH, Page.EXPORT_DONE -> AccountExportScreen(page, state, device, transfers)
        Page.HOME -> HomePager(state, device, transfers)
        Page.CAMERA -> if (state.page == page) CameraScreen(state, transfers)
        Page.IMPORT -> ImportScreen(state)
        Page.QR_AUTH, Page.QR -> ExportQrScreen(page, state, device, transfers)
        Page.EDIT -> AccountEditor(state)
        Page.REORDER -> ReorderScreen(state)
        Page.ICON_PACKS -> IconPacksScreen(state, transfers)
        Page.ENABLE, Page.PASSWORD, Page.REMOVE_LOCK -> SecurityScreen(page, state, device)
    }
}
