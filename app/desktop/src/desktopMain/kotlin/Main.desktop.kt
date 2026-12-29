import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import dev.nucleusframework.application.DecoratedWindow
import dev.nucleusframework.application.NucleusWindow
import dev.nucleusframework.application.nucleusApplication
import dev.nucleusframework.application.withFileKitDialogSettings
import dev.nucleusframework.window.NucleusDecoratedWindowTheme
import dev.nucleusframework.window.TitleBar
import dev.nucleusframework.window.WindowScaffold
import dev.nucleusframework.window.styling.TitleBarColors
import dev.nucleusframework.window.styling.TitleBarMetrics
import dev.nucleusframework.window.styling.TitleBarStyle
import dev.nucleusframework.window.tao.v2.WindowBoundsProvider
import dev.nucleusframework.window.tao.v2.WindowPositionProvider
import dev.nucleusframework.window.tao.v2.WindowSizeProvider
import dev.nucleusframework.window.tao.v2.rememberWindowState
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.openFilePicker
import io.github.vinceglb.filekit.dialogs.openFileSaver
import kotlinx.coroutines.flow.drop
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.platform.DesktopAppController
import top.yukonga.authix.platform.DesktopClipboardBridge
import top.yukonga.authix.platform.DesktopFilePicker
import top.yukonga.authix.resources.Res
import top.yukonga.authix.resources.app_name
import top.yukonga.authix.resources.mark
import top.yukonga.authix.ui.AuthixContent
import top.yukonga.authix.ui.AuthixTheme
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.io.File

@OptIn(ExperimentalComposeUiApi::class)
fun main(args: Array<String>) = nucleusApplication(args) {
    val windowState = rememberWindowState(
        initialBoundsProvider = WindowBoundsProvider(
            sizeProvider = WindowSizeProvider.Fixed(1200.dp, 800.dp),
            positionProvider = WindowPositionProvider.AlignedToScreenAvailableBounds(Alignment.Center),
        ),
    )
    val isHotReloadMode = System.getProperty("app.mode") == "hot"
    val scope = rememberCoroutineScope()
    val hostWindow = remember { mutableStateOf<NucleusWindow?>(null) }
    val filePicker = remember { NucleusFilePicker { hostWindow.value } }
    val controller = remember(scope) { DesktopAppController(scope) { filePicker } }
    val appTitle = stringResource(Res.string.app_name)

    AuthixTheme(state = controller.state, systemIsDark = isSystemInDarkTheme()) {
        val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
        val titleBarStyle = TitleBarStyle(
            colors = TitleBarColors(
                background = MiuixTheme.colorScheme.surface,
                inactiveBackground = MiuixTheme.colorScheme.surface,
                content = MiuixTheme.colorScheme.onSurface,
                border = Color.Transparent,
            ),
            metrics = TitleBarMetrics(height = 40.dp),
        )

        NucleusDecoratedWindowTheme(isDark = isDark, titleBarStyle = titleBarStyle) {
            DecoratedWindow(
                onCloseRequest = {
                    controller.close()
                    exitApplication()
                },
                state = windowState,
                alwaysOnTop = isHotReloadMode,
                title = appTitle,
                icon = painterResource(Res.drawable.mark),
                minSize = DpSize(380.dp, 600.dp),
            ) {
                val clipboard = LocalClipboard.current
                DisposableEffect(nucleusWindow, clipboard) {
                    hostWindow.value = nucleusWindow
                    controller.clipboard.attach(
                        object : DesktopClipboardBridge {
                            override suspend fun writeText(text: String) {
                                clipboard.setClipEntry(ClipEntry(StringSelection(text)))
                            }

                            override suspend fun readText(): String? {
                                val transferable = clipboard.getClipEntry()?.nativeClipEntry as? Transferable
                                    ?: return null
                                if (!transferable.isDataFlavorSupported(DataFlavor.stringFlavor)) return null
                                return transferable.getTransferData(DataFlavor.stringFlavor) as? String
                            }
                        },
                    )
                    onDispose {
                        controller.clipboard.attach(null)
                        if (hostWindow.value === nucleusWindow) hostWindow.value = null
                    }
                }

                LaunchedEffect(nucleusWindow) {
                    nucleusWindow.focusFlow.drop(1).collect { focused ->
                        controller.onWindowFocusChanged(focused)
                    }
                }
                LaunchedEffect(nucleusWindow) {
                    nucleusWindow.minimizedFlow.drop(1).collect { minimized ->
                        if (minimized) controller.onWindowMinimized() else controller.onWindowRestored()
                    }
                }

                val titleBar: @Composable () -> Unit = {
                    TitleBar {
                        Row(
                            modifier = Modifier.align(Alignment.Start),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Spacer(Modifier.width(10.dp))
                            Image(
                                painter = painterResource(Res.drawable.mark),
                                contentDescription = appTitle,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = appTitle,
                                style = MiuixTheme.textStyles.body2,
                            )
                        }
                    }
                }

                WindowScaffold(
                    modifier = Modifier.background(MiuixTheme.colorScheme.surface),
                    titleBar = titleBar.takeUnless { state.isFullscreen },
                ) { padding ->
                    Box(Modifier.fillMaxSize().padding(padding)) {
                        AuthixContent(
                            state = controller.state,
                            device = controller.device,
                            transfers = controller.transfers,
                            inMultiWindow = true,
                            supportsScreenshotProtection = false,
                        )
                    }
                }
            }
        }
    }
}

private class NucleusFilePicker(
    private val windowProvider: () -> NucleusWindow?,
) : DesktopFilePicker {
    override suspend fun openFile(title: String, extensions: List<String>?): File? {
        val window = windowProvider() ?: return null
        val type = if (extensions.isNullOrEmpty()) FileKitType.File() else FileKitType.File(extensions)
        return window.withFileKitDialogSettings(FileKitDialogSettings(title = title)) { settings ->
            FileKit.openFilePicker(
                type = type,
                dialogSettings = settings,
            )?.file
        }
    }

    override suspend fun saveFile(title: String, suggestedName: String, extension: String): File? {
        val window = windowProvider() ?: return null
        return window.withFileKitDialogSettings(FileKitDialogSettings(title = title)) { settings ->
            FileKit.openFileSaver(
                suggestedName = suggestedName,
                defaultExtension = extension,
                dialogSettings = settings,
            )?.file
        }
    }
}
