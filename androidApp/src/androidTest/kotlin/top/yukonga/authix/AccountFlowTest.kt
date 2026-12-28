package top.yukonga.authix

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import top.yukonga.authix.qr.QrImages
import top.yukonga.authix.resources.*
import top.yukonga.authix.security.AndroidPreferences
import top.yukonga.authix.security.DeviceBinding
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.storage.AtomicVaultFile
import top.yukonga.authix.ui.AuthixApp
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.transfer.plain.AccountFormat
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
                override fun openAccounts(): Unit = error("Unexpected account picker")
                override fun createAccounts(format: AccountFormat): Unit = error("Unexpected account destination")
                override fun chooseImage(): Unit = error("Unexpected image picker")
                override fun requestCamera(): Unit = error("Unexpected camera")
                override suspend fun encode(value: String) = QrImages.encode(value)
                @Composable override fun Camera() { error("Unexpected camera") }
            }
            compose.setContent { AuthixApp(state, device, transfers, inMultiWindow = false) }
            compose.runOnIdle { state.start(); state.resume() }
            awaitText(label(Res.string.create_vault))
            compose.onNodeWithText(label(Res.string.skip_lock)).performScrollTo().performClick()
            compose.onNodeWithText(label(Res.string.cancel)).performClick()
            enter(label(Res.string.password_create), "SampleTestPassword")
            enter(label(Res.string.password_confirm), "SampleTestPassword")
            compose.onNodeWithText(label(Res.string.create_vault)).performClick()
            awaitText(label(Res.string.account_empty))
            compose.onNodeWithContentDescription(label(Res.string.account_add)).performClick()
            compose.onNodeWithText(label(Res.string.account_manual)).performClick()
            enter(label(Res.string.account_name), "AccountTest")
            compose.onNodeWithText(label(Res.string.save)).performScrollTo().performClick()
            val keyError = compose.onNodeWithText(label(Res.string.validation_key_required))
            keyError.assertIsDisplayed()
            enter(label(Res.string.account_key), "JBSWY3DPEHPK3PXP")
            keyError.assertDoesNotExist()
            compose.runOnIdle { state.hide() }
            compose.onNodeWithText("AccountTest").assertDoesNotExist()
            compose.runOnIdle { state.resume() }
            awaitText("AccountTest")
            compose.onNodeWithText(label(Res.string.save)).performScrollTo().performClick()
            awaitText("AccountTest")
            compose.onNodeWithText("AccountTest").performClick()
            compose.waitUntil(5_000) { copied.isNotEmpty() }
            assertEquals(6, copied.length)
            // A live task preview can take focus before the activity receives onPause.
            compose.runOnIdle { state.windowFocusChanged(focused = false, systemUi = false) }
            compose.onNodeWithText("AccountTest", useUnmergedTree = true).assertDoesNotExist()
            compose.onNodeWithContentDescription(label(Res.string.settings), useUnmergedTree = true).assertDoesNotExist()
            compose.runOnIdle { state.windowFocusChanged(focused = true, systemUi = false) }
            awaitText("AccountTest")
            // Inspect descendants even when the system overlay owns accessibility focus.
            compose.runOnIdle { state.hide(systemUi = true) }
            compose.onNodeWithContentDescription(label(Res.string.settings), useUnmergedTree = true).assertIsDisplayed()
            compose.onNodeWithText("AccountTest", useUnmergedTree = true).assertDoesNotExist()
            compose.onNodeWithContentDescription(label(Res.string.account_manage), useUnmergedTree = true).assertDoesNotExist()
            compose.runOnIdle { state.resume() }
            awaitText("AccountTest")
            compose.onNodeWithContentDescription(label(Res.string.account_manage)).performClick()
            compose.onNodeWithText(label(Res.string.account_transfer_qr)).performScrollTo().performClick()
            awaitText(label(Res.string.transfer_show_qr))
            enter(label(Res.string.password_label), "SampleTestPassword")
            compose.onNodeWithText(label(Res.string.transfer_show_qr)).performScrollTo().performClick()
            awaitText(label(Res.string.transfer_qr_timeout))
            compose.runOnIdle { state.windowFocusChanged(focused = false, systemUi = false) }
            compose.runOnIdle { state.windowFocusChanged(focused = true, systemUi = false) }
            compose.onNodeWithContentDescription(label(Res.string.transfer_qr_description), useUnmergedTree = true).assertDoesNotExist()
            compose.onNodeWithText(label(Res.string.account_delete)).performScrollTo().performClick()
            compose.onNodeWithText(label(Res.string.cancel)).performClick()
            compose.onNodeWithContentDescription(label(Res.string.back)).performClick()
            awaitText("AccountTest")
            compose.onNodeWithContentDescription(label(Res.string.settings)).performClick()
            awaitText(label(Res.string.change_password))
            val settingsRow = compose.onNodeWithText(label(Res.string.change_password), useUnmergedTree = true)
            compose.runOnIdle { state.hide(systemUi = true) }
            settingsRow.assertIsDisplayed()
            compose.runOnIdle { state.leave() }
            settingsRow.assertDoesNotExist()
            compose.runOnIdle { state.resume() }
            compose.onNodeWithText(label(Res.string.change_password)).performClick()
            awaitText(label(Res.string.password_current))
            compose.onNodeWithContentDescription(label(Res.string.back)).performClick()
            awaitText(label(Res.string.lock_now))
            compose.onNodeWithText(label(Res.string.lock_now)).performScrollTo().performClick()
            awaitText(label(Res.string.unlock))
            compose.onNodeWithText("AccountTest").assertDoesNotExist()
            val password = compose.onNode(hasContentDescription(label(Res.string.password_label)) and hasSetTextAction())
            password.assertIsNotFocused()
            compose.runOnIdle { state.hide(systemUi = true) }
            compose.onNodeWithText(label(Res.string.unlock_hint), useUnmergedTree = true).assertIsDisplayed()
            compose.onNodeWithContentDescription(label(Res.string.password_label), useUnmergedTree = true).assertDoesNotExist()
            compose.runOnIdle { state.leave() }
            compose.runOnIdle { state.resume() }
            password.assertIsFocused()
            password.performTextInput("SampleTestPassword")
            compose.onNodeWithText(label(Res.string.unlock)).performClick()
            awaitText("AccountTest")
            compose.onNodeWithContentDescription(label(Res.string.settings)).performClick()
            awaitText(label(Res.string.auto_prompt))
            compose.onNodeWithText(label(Res.string.auto_prompt)).performScrollTo().performClick()
            compose.onNodeWithText(label(Res.string.lock_now)).performScrollTo().performClick()
            awaitText(label(Res.string.unlock))
            compose.runOnIdle { state.hide(); state.leave() }
            compose.runOnIdle { state.resume() }
            password.assertIsNotFocused()
            compose.onNodeWithText(label(Res.string.unlock)).performClick()
            password.assertIsFocused()
            enter(label(Res.string.password_label), "SampleTestPassword")
            compose.onNodeWithText(label(Res.string.unlock)).performClick()
            awaitText("AccountTest")

            compose.onNodeWithContentDescription(label(Res.string.account_search)).performClick()
            val query = compose.onNode(hasSetTextAction())
            val noMatches = compose.onNodeWithText(label(Res.string.account_no_matches))
            query.assertIsFocused()
            compose.onNodeWithText("AccountTest").assertDoesNotExist()
            noMatches.assertDoesNotExist()
            query.performTextInput("   ")
            compose.onNodeWithText("AccountTest").assertDoesNotExist()
            noMatches.assertDoesNotExist()
            query.performTextInput("tEsT ")
            compose.onNodeWithText("AccountTest").assertIsDisplayed()
            query.performTextInput("missing")
            noMatches.assertIsDisplayed()
            compose.onNodeWithText("AccountTest").assertDoesNotExist()
            query.performTextClearance()
            noMatches.assertDoesNotExist()
            compose.onNodeWithText("AccountTest").assertDoesNotExist()
        } finally {
            scope.cancel()
            dir.deleteRecursively()
        }
    }
}
