import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import dev.nucleusframework.darkmodedetector.isSystemInDarkMode
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.platform.DesktopAppController
import top.yukonga.authix.resources.Res
import top.yukonga.authix.resources.app_name
import top.yukonga.authix.resources.mark
import top.yukonga.authix.ui.AuthixContent
import top.yukonga.authix.ui.AuthixTheme
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.LocalMiuixWindowInfo
import top.yukonga.miuix.kmp.window.LocalWindowState
import top.yukonga.miuix.kmp.window.MiuixCaptionBar
import top.yukonga.miuix.kmp.window.MiuixWindow
import top.yukonga.miuix.kmp.window.MiuixWindowBackgroundType
import top.yukonga.miuix.kmp.window.MiuixWindowProperties
import top.yukonga.miuix.kmp.window.WindowDraggableArea
import java.awt.Frame
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.awt.event.WindowFocusListener

@OptIn(ExperimentalComposeUiApi::class)
fun main() = application {
    val windowState = rememberWindowState(
        size = DpSize(1200.dp, 800.dp),
        position = WindowPosition.Aligned(Alignment.Center),
    )
    val isHotReloadMode = System.getProperty("app.mode") == "hot"
    val scope = rememberCoroutineScope()
    val hostFrame = remember { mutableStateOf<Frame?>(null) }
    val controller = remember(scope) { DesktopAppController(scope) { hostFrame.value } }
    val systemIsDark = isSystemInDarkMode()
    val appTitle = stringResource(Res.string.app_name)

    AuthixTheme(state = controller.state, systemIsDark = systemIsDark) {
        val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
        MiuixWindow(
            state = windowState,
            onCloseRequest = {
                controller.close()
                exitApplication()
            },
            alwaysOnTop = isHotReloadMode,
            title = appTitle,
            icon = painterResource(Res.drawable.mark),
            properties = MiuixWindowProperties.default(
                minSize = DpSize(380.dp, 600.dp),
                captionButtonIsDarkTheme = isDark,
                backgroundIsDarkTheme = isDark,
                backgroundType = when {
                    MiuixWindowBackgroundType.Vibrancy.isSupported() -> MiuixWindowBackgroundType.Vibrancy
                    MiuixWindowBackgroundType.Mica.isSupported() -> MiuixWindowBackgroundType.Mica
                    else -> MiuixWindowBackgroundType.None
                },
            ),
        ) {
            DisposableEffect(window) {
                hostFrame.value = window
                val focusListener = object : WindowFocusListener {
                    override fun windowGainedFocus(e: WindowEvent?) = controller.onWindowFocusChanged(true)
                    override fun windowLostFocus(e: WindowEvent?) = controller.onWindowFocusChanged(false)
                }
                val windowListener = object : WindowAdapter() {
                    override fun windowIconified(e: WindowEvent?) = controller.onWindowMinimized()
                    override fun windowDeiconified(e: WindowEvent?) = controller.onWindowRestored()
                }
                window.addWindowFocusListener(focusListener)
                window.addWindowListener(windowListener)
                onDispose {
                    window.removeWindowFocusListener(focusListener)
                    window.removeWindowListener(windowListener)
                    if (hostFrame.value === window) hostFrame.value = null
                }
            }

            val isFullscreen = LocalWindowState.current.placement == WindowPlacement.Fullscreen
            val captionBarHeight = LocalMiuixWindowInfo.current.captionBarHeight
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MiuixTheme.colorScheme.surface),
            ) {
                if (!isFullscreen && captionBarHeight > 0.dp) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(captionBarHeight)
                            .background(MiuixTheme.colorScheme.surface),
                    ) {
                        WindowDraggableArea()
                        MiuixCaptionBar {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Spacer(Modifier.width(8.dp))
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
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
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
