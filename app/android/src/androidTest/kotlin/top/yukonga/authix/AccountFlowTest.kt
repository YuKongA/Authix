package top.yukonga.authix

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import top.yukonga.authix.qr.QrImages
import top.yukonga.authix.resources.Res
import top.yukonga.authix.resources.account_add
import top.yukonga.authix.resources.account_delete
import top.yukonga.authix.resources.account_empty
import top.yukonga.authix.resources.account_key
import top.yukonga.authix.resources.account_manual
import top.yukonga.authix.resources.account_name
import top.yukonga.authix.resources.account_no_matches
import top.yukonga.authix.resources.account_search
import top.yukonga.authix.resources.account_title
import top.yukonga.authix.resources.account_transfer_qr
import top.yukonga.authix.resources.auto_prompt
import top.yukonga.authix.resources.back
import top.yukonga.authix.resources.cancel
import top.yukonga.authix.resources.change_password
import top.yukonga.authix.resources.create_vault
import top.yukonga.authix.resources.cross_axis_interception
import top.yukonga.authix.resources.lock_delay
import top.yukonga.authix.resources.password_confirm
import top.yukonga.authix.resources.password_create
import top.yukonga.authix.resources.password_current
import top.yukonga.authix.resources.password_label
import top.yukonga.authix.resources.save
import top.yukonga.authix.resources.security
import top.yukonga.authix.resources.settings
import top.yukonga.authix.resources.skip_lock
import top.yukonga.authix.resources.tap_to_copy
import top.yukonga.authix.resources.transfer_qr_description
import top.yukonga.authix.resources.transfer_qr_timeout
import top.yukonga.authix.resources.transfer_show_qr
import top.yukonga.authix.resources.unlock
import top.yukonga.authix.resources.unlock_hint
import top.yukonga.authix.resources.validation_key_required
import top.yukonga.authix.security.AndroidPreferences
import top.yukonga.authix.security.DeviceBinding
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.storage.AtomicVaultFile
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.transfer.plain.AccountFormat
import top.yukonga.authix.ui.AuthixApp
import top.yukonga.authix.ui.AuthixState
import top.yukonga.authix.ui.Preferences
import top.yukonga.authix.vault.VaultStore
import java.nio.file.Files

class AccountFlowTest {
    @get:Rule val compose = createComposeRule()

    private var copied = ""

    private fun awaitText(label: String) = compose.waitUntil(12_000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
    private fun enter(label: String, text: String) = compose.onNode(hasContentDescription(label) and hasSetTextAction()).performTextInput(text)

    private fun withApp(modifier: Modifier = Modifier, test: (AuthixState) -> Unit) {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = Files.createTempDirectory(ctx.noBackupFilesDir.toPath(), "account-ui").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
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
            override var crossAxisInterception = true
            override var tapToCopy = true
        }
        val state = AuthixState(scope, VaultStore(AtomicVaultFile(dir)), { 0L }, prefs, device) { copied = it }
        try {
            val transfers = object : TransferHost {
                override fun openBackup(): Unit = error("Unexpected backup picker")
                override fun createBackup(): Unit = error("Unexpected backup destination")
                override fun openAccounts(): Unit = error("Unexpected account picker")
                override fun createAccounts(format: AccountFormat): Unit = error("Unexpected account destination")
                override fun openIconPack(): Unit = error("Unexpected icon pack picker")
                override fun chooseImage(): Unit = error("Unexpected image picker")
                override fun requestCamera(): Unit = error("Unexpected camera")
                override suspend fun encode(value: String) = QrImages.encode(value)

                @Composable override fun Camera() {
                    error("Unexpected camera")
                }
            }
            compose.setContent { Box(modifier) { AuthixApp(state, device, transfers, inMultiWindow = false) } }
            compose.runOnIdle {
                state.start()
                state.resume()
            }
            awaitText(label(Res.string.create_vault))
            test(state)
        } finally {
            scope.cancel()
            dir.deleteRecursively()
        }
    }

    private fun createVault() {
        enter(label(Res.string.password_create), "SampleTestPassword")
        enter(label(Res.string.password_confirm), "SampleTestPassword")
        compose.onNodeWithText(label(Res.string.create_vault)).performScrollTo().performClick()
        awaitText(label(Res.string.account_empty))
    }

    @Test fun systemOverlayDuringPageSnapRestoresTheAlignedTab() = withApp(Modifier.testTag("viewport")) { state ->
        createVault()
        val empty = compose.onNodeWithText(label(Res.string.account_empty), useUnmergedTree = true)
        val aligned = empty.getUnclippedBoundsInRoot().left
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithTag("viewport").performTouchInput {
                swipe(percentOffset(.85f, .55f), percentOffset(.57f, .55f), 240)
            }
            compose.mainClock.advanceTimeBy(32)
            assertTrue("Interrupt a partially visible page", empty.getUnclippedBoundsInRoot().left < aligned)
            compose.runOnIdle { state.hide(systemUi = true) }
            compose.mainClock.advanceTimeBy(64)
            compose.runOnIdle { state.resume() }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.onNodeWithContentDescription(label(Res.string.account_title)).assertIsSelected()
        assertEquals(aligned, empty.getUnclippedBoundsInRoot().left)
    }

    @Test fun verticalDragScrollsIncomingSettingsBeforePagerSettles() = withApp(
        Modifier.heightIn(max = 540.dp).testTag("viewport"),
    ) {
        createVault()
        val settings = compose.onNodeWithContentDescription(label(Res.string.settings))
        val row = compose.onNodeWithText(label(Res.string.change_password))
        settings.performClick()
        val initial = row.getUnclippedBoundsInRoot()
        compose.onNodeWithContentDescription(label(Res.string.account_title)).performClick()
        compose.onNodeWithText(label(Res.string.account_empty)).assertIsDisplayed()

        val viewport = compose.onNodeWithTag("viewport")
        compose.mainClock.autoAdvance = false
        try {
            viewport.performTouchInput { swipe(percentOffset(.92f, .55f), percentOffset(.25f, .55f), 200) }
            // Start a second pointer cycle while the incoming page is still snapping into place.
            compose.mainClock.advanceTimeBy(32)
            val incoming = compose.onNodeWithText(label(Res.string.change_password), useUnmergedTree = true)
            assertTrue("Settings must still be moving", incoming.getUnclippedBoundsInRoot().left > initial.left)
            viewport.performTouchInput { swipe(percentOffset(.78f, .72f), percentOffset(.78f, .24f), 200) }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        settings.assertIsSelected()
        assertTrue("The first vertical drag was lost", row.getUnclippedBoundsInRoot().top < initial.top)
    }

    @Test fun disablingCrossAxisInterceptionStillAllowsSwipingBetweenPages() = withApp(Modifier.testTag("viewport")) {
        createVault()
        val settings = compose.onNodeWithContentDescription(label(Res.string.settings))
        settings.performClick()
        compose.onNodeWithText(label(Res.string.cross_axis_interception)).performScrollTo().performClick()
        val viewport = compose.onNodeWithTag("viewport")
        viewport.performTouchInput { swipe(percentOffset(.24f, .55f), percentOffset(.92f, .55f), 240) }
        compose.onNodeWithText(label(Res.string.account_empty)).assertIsDisplayed()
        viewport.performTouchInput { swipe(percentOffset(.92f, .55f), percentOffset(.24f, .55f), 240) }
        settings.assertIsSelected()
    }

    @Test fun createEditCopyAndLock() = withApp { state ->
        compose.onNodeWithText(label(Res.string.skip_lock)).performScrollTo().performClick()
        compose.onNodeWithText(label(Res.string.cancel)).performClick()
        createVault()
        val accountsTab = compose.onNodeWithContentDescription(label(Res.string.account_title))
        val settingsTab = compose.onNodeWithContentDescription(label(Res.string.settings))
        accountsTab.assertIsSelected()
        compose.onNodeWithContentDescription(label(Res.string.account_add)).performClick()
        settingsTab.assertDoesNotExist()
        compose.onNodeWithText(label(Res.string.account_manual)).performClick()
        settingsTab.assertDoesNotExist()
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
        copied = ""
        settingsTab.performClick()
        compose.onNode(hasScrollToNodeAction() and hasAnyDescendant(hasText(label(Res.string.security))))
            .performScrollToNode(hasText(label(Res.string.tap_to_copy)))
        compose.onNodeWithText(label(Res.string.tap_to_copy)).performClick()
        accountsTab.performClick()
        awaitText("AccountTest")
        compose.onNodeWithText("AccountTest").performClick()
        awaitText(label(Res.string.account_delete))
        assertEquals("", copied)
        compose.onNodeWithContentDescription(label(Res.string.back)).performClick()
        awaitText("AccountTest")
        settingsTab.performClick()
        compose.onNode(hasScrollToNodeAction() and hasAnyDescendant(hasText(label(Res.string.security))))
            .performScrollToNode(hasText(label(Res.string.tap_to_copy)))
        compose.onNodeWithText(label(Res.string.tap_to_copy)).performClick()
        accountsTab.performClick()
        awaitText("AccountTest")
        // Losing window focus (e.g. notification shade) keeps normal pages visible; pausing hides them.
        compose.runOnIdle { state.windowFocusChanged(focused = false, systemUi = false) }
        compose.onNodeWithText("AccountTest", useUnmergedTree = true).assertIsDisplayed()
        compose.runOnIdle { state.windowFocusChanged(focused = true, systemUi = false) }
        compose.runOnIdle { state.hide() }
        compose.onNodeWithText("AccountTest", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithContentDescription(label(Res.string.settings), useUnmergedTree = true).assertDoesNotExist()
        compose.runOnIdle { state.resume() }
        awaitText("AccountTest")
        // Inspect descendants even when the system overlay owns accessibility focus.
        compose.runOnIdle { state.hide(systemUi = true) }
        compose.onNodeWithContentDescription(label(Res.string.settings), useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("AccountTest", useUnmergedTree = true).assertDoesNotExist()
        compose.runOnIdle { state.resume() }
        awaitText("AccountTest")
        compose.onNodeWithText("AccountTest").performTouchInput { longClick() }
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
        settingsTab.performClick()
        awaitText(label(Res.string.change_password))
        settingsTab.assertIsSelected()
        compose.onNodeWithContentDescription(label(Res.string.account_add)).assertDoesNotExist()
        accountsTab.performClick()
        awaitText("AccountTest")
        accountsTab.assertIsSelected()
        settingsTab.performClick()
        awaitText(label(Res.string.change_password))
        val settingsRow = compose.onNodeWithText(label(Res.string.change_password), useUnmergedTree = true)
        compose.runOnIdle { state.hide(systemUi = true) }
        settingsRow.assertIsDisplayed()
        compose.runOnIdle { state.leave() }
        settingsRow.assertDoesNotExist()
        compose.runOnIdle { state.resume() }
        compose.onNodeWithText(label(Res.string.change_password)).performClick()
        awaitText(label(Res.string.password_current))
        settingsTab.assertDoesNotExist()
        compose.onNodeWithContentDescription(label(Res.string.back)).performClick()
        awaitText(label(Res.string.lock_delay))
        settingsTab.assertIsSelected()
        compose.runOnIdle { state.lock() }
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
        accountsTab.assertIsSelected()
        settingsTab.performClick()
        awaitText(label(Res.string.auto_prompt))
        compose.onNodeWithText(label(Res.string.auto_prompt)).performScrollTo().performClick()
        compose.runOnIdle { state.lock() }
        awaitText(label(Res.string.unlock))
        compose.runOnIdle {
            state.hide()
            state.leave()
        }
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
        settingsTab.assertIsDisplayed()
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
        settingsTab.performClick()
        awaitText(label(Res.string.lock_delay))
        settingsTab.assertIsSelected()
    }
}
