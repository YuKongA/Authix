package top.yukonga.authix

import android.view.WindowManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class UnlockDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun coldStartAndRecreationOnlyShowSecureGate() {
        repeat(2) { pass ->
            if (pass == 1) compose.activityRule.scenario.recreate()
            compose.waitUntil(10_000) {
                listOf("解锁", "跳过应用锁", "使用指纹或锁屏密码").any {
                    compose.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty()
                }
            }
            compose.onNodeWithText("Authix").assertIsDisplayed()
            compose.onNodeWithText("立即锁定").assertDoesNotExist()
            compose.runOnIdle {
                assertTrue(compose.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
            }
        }
    }
}
