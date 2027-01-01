package top.yukonga.authix

import android.view.WindowManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import top.yukonga.authix.resources.Res
import top.yukonga.authix.resources.app_name
import top.yukonga.authix.resources.lock_delay
import top.yukonga.authix.resources.skip_lock
import top.yukonga.authix.resources.unlock
import top.yukonga.authix.resources.use_device

internal fun label(resource: StringResource): String = runBlocking { getString(resource) }

class UnlockDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun coldStartAndRecreationOnlyShowSecureGate() {
        val gateActions = listOf(Res.string.unlock, Res.string.skip_lock, Res.string.use_device).map(::label)
        repeat(2) { pass ->
            if (pass == 1) compose.activityRule.scenario.recreate()
            compose.waitUntil(10_000) {
                gateActions.any {
                    compose.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty()
                }
            }
            compose.onNodeWithText(label(Res.string.app_name)).assertIsDisplayed()
            compose.onNodeWithText(label(Res.string.lock_delay)).assertDoesNotExist()
            compose.runOnIdle {
                assertTrue(compose.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
            }
        }
    }
}
