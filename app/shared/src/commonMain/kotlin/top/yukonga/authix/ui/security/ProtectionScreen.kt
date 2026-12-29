package top.yukonga.authix.ui.security

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.resources.*
import top.yukonga.authix.security.DeviceBinding
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.transfer.ImportPreview.Source
import top.yukonga.authix.ui.*
import top.yukonga.authix.vault.Protection
import top.yukonga.authix.vault.VaultAccess
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ProtectionScreen(page: Page, state: AuthixState, device: DeviceUnlock) {
    val skip = remember { ModalFocus() }
    val preview = if (page == Page.RESTORE_SETUP) state.preview ?: return else null
    val title = when (preview?.source) {
        null -> Res.string.enable_app_lock
        Source.BACKUP -> Res.string.restore_here
        else -> Res.string.import_here
    }
    Form(stringResource(title), state::back, skip.background()) {
        if (preview != null) {
            val count = preview.rows.size
            val ready = if (preview.source == Source.BACKUP) Res.plurals.restore_ready else Res.plurals.import_ready
            NoticeCard(NoticeTone.SUCCESS, title = pluralStringResource(ready, count, count))
        }
        ProtectionOptions(page, state, device, skip)
    }
}

@Composable
internal fun ProtectionOptions(
    page: Page,
    state: AuthixState,
    device: DeviceUnlock,
    skip: ModalFocus,
) {
    val available = remember(device) { device.available }
    val interactive = state.display == AppDisplay.FOREGROUND
    val importing = page == Page.RESTORE_SETUP && state.preview?.source != Source.BACKUP
    var useDevice by remember(available) { mutableStateOf(available) }
    AnimatedContent(
        targetState = useDevice,
        modifier = Modifier.fillMaxWidth(),
        transitionSpec = { noticeSwapTransition() },
        label = "ProtectionMode",
    ) { deviceMode ->
        SmoothSpacedColumn(spacing = 12.dp, modifier = Modifier.fillMaxWidth()) {
            if (deviceMode) {
                NoticeCard(NoticeTone.INFO, body = stringResource(Res.string.device_setup_hint))
                ErrorBanner(state.error)
                val action = when {
                    importing -> Res.string.verify_import
                    page == Page.RESTORE_SETUP -> Res.string.verify_restore
                    else -> Res.string.use_device
                }
                Primary(stringResource(action), state.busy) {
                    state.setup(VaultAccess.Device(device))
                }
            } else {
                val password = remember { TextFieldState() }
                val confirm = remember { TextFieldState() }
                NoticeCard(
                    tone = if (available) NoticeTone.INFO else NoticeTone.WARNING,
                    body = stringResource(if (available) Res.string.password_setup_hint else Res.string.password_only_hint),
                )
                CapturedAnimatedVisibility(
                    visible = interactive,
                    enter = NoticeEnterTransition,
                    exit = ExitTransition.None,
                    label = "ProtectionPasswordFields",
                ) {
                    SecretCardGroup {
                        SecretInput(stringResource(Res.string.password_create), password, !state.busy, imeAction = ImeAction.Next)
                        SecretInput(stringResource(Res.string.password_confirm), confirm, !state.busy, imeAction = ImeAction.Done)
                    }
                }
                ErrorBanner(state.error)
                val action = when (page) {
                    Page.RESTORE_SETUP -> stringResource(if (importing) Res.string.import_accounts else Res.string.restore_accounts)
                    Page.LOCK_SETUP -> stringResource(Res.string.enable_app_lock)
                    else -> stringResource(Res.string.create_vault)
                }
                Primary(action, state.busy) {
                    val value = password.text.toString()
                    state.error = passwordError(value, confirm.text.toString())
                    if (state.error == null) state.setup(VaultAccess.Password(value))
                }
            }
        }
    }
    if (available) {
        TextButton(stringResource(if (useDevice) Res.string.use_password else Res.string.use_device), {
            state.error = null
            useDevice = !useDevice
        }, Modifier.fillMaxWidth(), enabled = !state.busy)
    }
    if (page != Page.LOCK_SETUP) {
        TextButton(stringResource(Res.string.skip_lock), skip::open, Modifier.fillMaxWidth().focusRequester(skip.trigger), enabled = !state.busy)
        GlassDialog(
            show = skip.visible, backdrop = LocalPageBackdrop.current, title = stringResource(Res.string.skip_lock_title),
            summary = stringResource(Res.string.lock_off_warning),
            onDismissRequest = skip::dismiss,
            onDismissFinished = { skip.finishExit(returnFocus = state.page == page) },
        ) {
            skip.Panel {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassDialogButton(skip::dismiss, Modifier.weight(1f).focusRequester(skip.first), enabled = skip.visible) {
                        Text(stringResource(Res.string.cancel), style = MiuixTheme.textStyles.button)
                    }
                    GlassDialogButton(
                        onClick = {
                            if (skip.visible && state.page == page && !state.busy) {
                                skip.dismiss()
                                state.setup(state.automatic)
                            }
                        },
                        modifier = Modifier.weight(1f).focusRequester(skip.last),
                        enabled = skip.visible && !state.busy,
                        role = GlassDialogButtonRole.Destructive,
                    ) {
                        val confirm = when {
                            importing -> Res.string.skip_import
                            page == Page.RESTORE_SETUP -> Res.string.skip_restore
                            else -> Res.string.skip_confirm
                        }
                        Text(stringResource(confirm), style = MiuixTheme.textStyles.button)
                    }
                }
            }
        }
    }
}

private enum class AuthPhase { CHECKING, AUTOMATIC, DEVICE, PASSWORD }

private sealed interface AuthNotice {
    data object None : AuthNotice
    data class Card(val tone: NoticeTone, val message: StringResource, val isError: Boolean = false) : AuthNotice
}

@Composable
private fun AuthNoticeSlot(notice: AuthNotice, label: String) {
    AnimatedContent(
        targetState = notice,
        modifier = Modifier.fillMaxWidth(),
        transitionSpec = {
            when {
                initialState == AuthNotice.None -> noticeEnterFromEmptyTransition()
                targetState == AuthNotice.None -> noticeExitToEmptyTransition()
                else -> noticeSwapTransition()
            }
        },
        label = label,
    ) { target ->
        when (target) {
            AuthNotice.None -> Box(Modifier.fillMaxWidth())
            is AuthNotice.Card -> NoticeCard(
                tone = target.tone,
                body = if (target.isError) errorMessage(target.message) else stringResource(target.message),
                live = target.isError,
            )
        }
    }
}

@Composable
internal fun Authorization(
    state: AuthixState,
    device: DeviceUnlock,
    action: String,
    authorize: (VaultAccess) -> Unit,
) {
    val mode = state.protection ?: return
    val binding = state.binding
    val unlocking = state.page == Page.LOCKED
    val interactive = state.display == AppDisplay.FOREGROUND
    val showControls = !unlocking || interactive
    val checking = mode.hasDevice && binding == null && unlocking
    val available = remember(device, mode, binding, unlocking) {
        mode.hasDevice && binding != DeviceBinding.INVALIDATED && (!unlocking || binding == DeviceBinding.READY) && device.available
    }
    var useDevice by remember(mode, available) { mutableStateOf(available || mode == Protection.DEVICE) }
    val passwordFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val phase = when {
        checking -> AuthPhase.CHECKING
        mode == Protection.AUTOMATIC -> AuthPhase.AUTOMATIC
        useDevice -> AuthPhase.DEVICE
        else -> AuthPhase.PASSWORD
    }
    val gateEnter = rememberGateControlsEnterTransition()
    val gateExit = rememberGateControlsExitTransition()
    // Keep the lower dock at its resting position while gliding in top-downward instead of rising from the bottom edge.
    // In password mode exit immediately without capturing a layer so the password field never lingers behind system UI.
    CapturedAnimatedVisibility(
        visible = showControls,
        enter = gateEnter,
        exit = if (phase == AuthPhase.PASSWORD) ExitTransition.None else gateExit,
        label = "AuthorizationControls",
    ) {
        SmoothSpacedColumn(spacing = 12.dp, modifier = Modifier.fillMaxWidth()) {
            AnimatedContent(
                targetState = phase,
                modifier = Modifier.fillMaxWidth(),
                transitionSpec = { noticeSwapTransition() },
                label = "AuthorizationPhase",
            ) { currentPhase ->
                SmoothSpacedColumn(spacing = 12.dp, modifier = Modifier.fillMaxWidth()) {
                    when (currentPhase) {
                        AuthPhase.CHECKING -> {
                            NoticeCard(NoticeTone.NEUTRAL, body = stringResource(Res.string.device_check))
                        }
                        AuthPhase.AUTOMATIC -> {
                            if (unlocking) {
                                ErrorBanner(state.error)
                                AnimatedNoticeVisibility(visible = state.error != null, label = "AutomaticRetry") {
                                    Primary(stringResource(Res.string.retry), state.busy) { state.unlock(state.automatic) }
                                }
                            } else {
                                NoticeCard(NoticeTone.WARNING, body = stringResource(Res.string.verify_without_lock))
                                ErrorBanner(state.error)
                                Primary(action, state.busy) { authorize(state.automatic) }
                            }
                        }
                        AuthPhase.DEVICE -> {
                            val notice = when {
                                binding == DeviceBinding.INVALIDATED -> AuthNotice.Card(NoticeTone.ERROR, Res.string.device_key_lost, isError = true)
                                state.error != null -> AuthNotice.Card(NoticeTone.ERROR, state.error!!, isError = true)
                                !available -> AuthNotice.Card(NoticeTone.WARNING, Res.string.device_unavailable)
                                !unlocking -> AuthNotice.Card(NoticeTone.INFO, Res.string.verify_device)
                                else -> AuthNotice.None
                            }
                            AuthNoticeSlot(notice, label = "DeviceAuthNotice")
                            AnimatedNoticeVisibility(
                                visible = binding != DeviceBinding.INVALIDATED,
                                label = "DeviceAuthAction",
                            ) {
                                Primary(if (unlocking) stringResource(Res.string.use_device) else action, state.busy) {
                                    authorize(VaultAccess.Device(device))
                                }
                            }
                        }
                        AuthPhase.PASSWORD -> {
                            val topNotice = when {
                                state.error != null -> AuthNotice.None
                                mode.hasDevice && !available -> AuthNotice.Card(
                                    NoticeTone.WARNING,
                                    if (binding == DeviceBinding.INVALIDATED) Res.string.device_key_recoverable else Res.string.device_fallback,
                                )
                                else -> AuthNotice.None
                            }
                            AuthNoticeSlot(topNotice, label = "PasswordAuthNotice")
                            val password = remember { TextFieldState() }
                            CapturedAnimatedVisibility(
                                visible = interactive,
                                enter = NoticeEnterTransition,
                                exit = ExitTransition.None,
                                label = "PasswordAuthField",
                            ) {
                                SecretCardGroup {
                                    SecretInput(
                                        stringResource(Res.string.password_label),
                                        password,
                                        !state.busy,
                                        Modifier.focusRequester(passwordFocus),
                                        imeAction = ImeAction.Done,
                                    )
                                }
                            }
                            ErrorBanner(state.error)
                            Primary(action, state.busy) {
                                if (password.text.isNotEmpty()) authorize(VaultAccess.Password(password.text.toString()))
                                else if (unlocking) {
                                    passwordFocus.requestFocus()
                                    keyboard?.show()
                                } else state.error = Res.string.password_required
                            }
                        }
                    }
                }
            }
            AnimatedNoticeVisibility(
                visible = !checking && available && mode.hasPassword,
                label = "AuthMethodSwitch",
            ) {
                TextButton(stringResource(if (useDevice) Res.string.use_password else Res.string.use_device), {
                    state.error = null
                    useDevice = !useDevice
                }, Modifier.fillMaxWidth(), enabled = !state.busy)
            }
        }
    }
    if (!checking && unlocking && interactive && mode != Protection.AUTOMATIC && state.unlockPromptPending &&
        !state.busy && LocalWindowInfo.current.isWindowFocused
    ) {
        LaunchedEffect(device, useDevice) {
            if (!state.takeUnlockPrompt()) return@LaunchedEffect
            if (!useDevice) passwordFocus.requestFocus()
            else if (available) authorize(VaultAccess.Device(device))
        }
    }
}
