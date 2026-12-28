package top.yukonga.authix

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import top.yukonga.authix.security.AndroidPreferences
import top.yukonga.authix.security.DeviceBinding
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.storage.AtomicVaultFile
import top.yukonga.authix.ui.AuthixApp
import top.yukonga.authix.transfer.TransferHost
import androidx.compose.runtime.Composable
import top.yukonga.authix.ui.AuthixState
import top.yukonga.authix.ui.Preferences
import top.yukonga.authix.vault.VaultStore
import java.nio.file.Files

class AccountFlowTest {
    @get:Rule val compose = createComposeRule()

    @Test fun createEditCopyAndLock() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = Files.createTempDirectory(ctx.noBackupFilesDir.toPath(), "account-ui").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        var copied = ""
        val device = object : DeviceUnlock {
            override val available = false
            override suspend fun bindingStatus() = DeviceBinding.UNAVAILABLE
            override suspend fun removeKey(): Unit = error("Unexpected device use")
            override suspend fun wrap(key: ByteArray, aad: ByteArray): ByteArray = error("Unexpected device use")
            override suspend fun unwrap(wrapped: ByteArray, aad: ByteArray): ByteArray = error("Unexpected device use")
        }
        val prefs = object : Preferences by AndroidPreferences(ctx) {
            override var lockDelay = 30_000L
            override var autoPrompt = true
        }
        val state = AuthixState(scope, VaultStore(AtomicVaultFile(dir)), { 0L }, prefs, device) { copied = it }
        fun awaitText(label: String) = compose.waitUntil(12_000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
        fun enter(label: String, text: String) = compose.onNode(hasContentDescription(label) and hasSetTextAction()).performTextInput(text)
        try {
            val transfers = object : TransferHost {
                override fun openBackup(): Unit = error("Unexpected backup picker")
                override fun createBackup(): Unit = error("Unexpected backup destination")
                override fun chooseImage(): Unit = error("Unexpected image picker")
                override fun requestCamera(): Unit = error("Unexpected camera")
                override suspend fun encode(value: String): Nothing = error("Unexpected export")
                @Composable override fun Camera() { error("Unexpected camera") }
            }
            compose.setContent { AuthixApp(state, device, transfers, inMultiWindow = false) }
            compose.runOnIdle { state.start(); state.resume() }
            awaitText("创建保险库")
            compose.onNodeWithText("跳过应用锁").performScrollTo().performClick()
            compose.onNodeWithText("取消").performClick()
            enter("设置软件密码", "SampleTestPassword")
            enter("确认软件密码", "SampleTestPassword")
            compose.onNodeWithText("创建保险库").performClick()
            awaitText("还没有账户")
            compose.onNodeWithContentDescription("添加账户").performClick()
            compose.onNodeWithText("手动输入").performClick()
            enter("账户名称", "AccountTest")
            enter("密钥（Base32）", "JBSWY3DPEHPK3PXP")
            compose.runOnIdle { state.hide() }
            compose.onNodeWithText("AccountTest").assertDoesNotExist()
            compose.runOnIdle { state.resume() }
            awaitText("AccountTest")
            compose.onNodeWithText("保存").performScrollTo().performClick()
            awaitText("AccountTest")
            compose.onNodeWithText("AccountTest").performClick()
            compose.waitUntil(5_000) { copied.isNotEmpty() }
            assertEquals(6, copied.length)
            compose.onNodeWithContentDescription("管理账户").performClick()
            compose.onNodeWithText("删除账户").performScrollTo().performClick()
            compose.onNodeWithText("取消").performClick()
            compose.onNodeWithContentDescription("返回").performClick()
            awaitText("AccountTest")
            compose.onNodeWithContentDescription("设置").performClick()
            awaitText("更改软件密码")
            compose.onNodeWithText("更改软件密码").performClick()
            awaitText("当前软件密码")
            compose.onNodeWithContentDescription("返回").performClick()
            awaitText("立即锁定")
            compose.onNodeWithText("立即锁定").performClick()
            awaitText("解锁")
            compose.onNodeWithText("AccountTest").assertDoesNotExist()
            enter("软件密码", "SampleTestPassword")
            compose.onNodeWithText("解锁").performClick()
            awaitText("AccountTest")
        } finally {
            scope.cancel()
            dir.deleteRecursively()
        }
    }
}
