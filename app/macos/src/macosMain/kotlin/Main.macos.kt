// Copyright 2027, Authix contributors
// SPDX-License-Identifier: Apache-2.0

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import kotlinx.coroutines.flow.MutableStateFlow
import platform.AppKit.NSApp
import platform.AppKit.NSApplication
import platform.AppKit.NSApplicationDelegateProtocol
import platform.Foundation.NSDistributedNotificationCenter
import platform.Foundation.NSNotification
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSUserDefaults
import platform.darwin.NSObject
import top.yukonga.authix.platform.MacosAppController
import top.yukonga.authix.ui.AuthixApp
import kotlin.system.exitProcess

private val isDarkThemeState = MutableStateFlow(false)
private val isActiveState = MutableStateFlow(true)

private class AppDelegate :
    NSObject(),
    NSApplicationDelegateProtocol {
    override fun applicationShouldTerminateAfterLastWindowClosed(sender: NSApplication): Boolean = true

    override fun applicationWillTerminate(notification: NSNotification) {
        exitProcess(0)
    }

    override fun applicationDidFinishLaunching(notification: NSNotification) {
        updateThemeMode()
        NSDistributedNotificationCenter.defaultCenter().addObserverForName(
            name = "AppleInterfaceThemeChangedNotification",
            `object` = null,
            queue = NSOperationQueue.mainQueue,
            usingBlock = { _: NSNotification? -> updateThemeMode() },
        )
    }

    override fun applicationDidBecomeActive(notification: NSNotification) {
        isActiveState.value = true
    }

    override fun applicationDidResignActive(notification: NSNotification) {
        isActiveState.value = false
    }

    private fun updateThemeMode() {
        val interfaceStyle = NSUserDefaults.standardUserDefaults.stringForKey("AppleInterfaceStyle")
        val dark = interfaceStyle != null && interfaceStyle.equals("Dark", ignoreCase = true)
        if (isDarkThemeState.value != dark) isDarkThemeState.value = dark
    }
}

fun main() {
    NSApplication.sharedApplication()
    val delegate = AppDelegate()
    NSApp?.setDelegate(delegate)

    Window(
        title = "Authix",
        size = DpSize(1200.dp, 800.dp),
    ) {
        ResourceEnvironmentFix {
            val scope = rememberCoroutineScope()
            val controller = remember(scope) { MacosAppController(scope) }
            val isDarkTheme by isDarkThemeState.collectAsState()
            val isActive by isActiveState.collectAsState()

            DisposableEffect(controller, isActive) {
                controller.onActiveChanged(isActive)
                onDispose {}
            }
            DisposableEffect(controller) {
                onDispose { controller.close() }
            }

            AuthixApp(
                state = controller.state,
                device = controller.device,
                transfers = controller.transfers,
                inMultiWindow = true,
                systemIsDark = isDarkTheme,
                supportsScreenshotProtection = false,
            )
        }
    }

    NSApp?.run()
}
