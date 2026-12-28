package top.yukonga.authix.ui.security

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.resources.*
import top.yukonga.authix.security.DeviceBinding
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.transfer.ImportPreview.Source
import top.yukonga.authix.ui.*
import top.yukonga.authix.vault.Protection
import top.yukonga.authix.vault.VaultAccess
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassDialogDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.squircle.isSquircleEnabled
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
    backdrop: LayerBackdrop? = null,
) {
    val available = remember(device) { device.available }
    val importing = page == Page.RESTORE_SETUP && state.preview?.source != Source.BACKUP
    var useDevice by remember(available) { mutableStateOf(available) }
    if (useDevice) {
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
        SecureGroup(backdrop) {
            SecretInput(stringResource(Res.string.password_create), password, !state.busy, imeAction = ImeAction.Next)
            SecretInput(stringResource(Res.string.password_confirm), confirm, !state.busy, imeAction = ImeAction.Done)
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

@Composable
internal fun Authorization(
    state: AuthixState,
    device: DeviceUnlock,
    action: String,
    backdrop: LayerBackdrop? = null,
    authorize: (VaultAccess) -> Unit,
) {
    val mode = state.protection ?: return
    val binding = state.binding
    val unlocking = state.page == Page.LOCKED
    if (mode.hasDevice && binding == null && unlocking) {
        NoticeCard(NoticeTone.NEUTRAL, body = stringResource(Res.string.device_check))
        return
    }
    val available = remember(device, mode, binding, unlocking) {
        mode.hasDevice && binding != DeviceBinding.INVALIDATED && (!unlocking || binding == DeviceBinding.READY) && device.available
    }
    var useDevice by remember(mode, available) { mutableStateOf(available || mode == Protection.DEVICE) }
    val passwordFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    when {
        mode == Protection.AUTOMATIC -> {
            if (state.page == Page.LOCKED) {
                ErrorBanner(state.error)
                if (state.error != null) Primary(stringResource(Res.string.retry), state.busy) { state.unlock(state.automatic) }
            } else {
                NoticeCard(NoticeTone.WARNING, body = stringResource(Res.string.verify_without_lock))
                ErrorBanner(state.error)
                Primary(action, state.busy) { authorize(state.automatic) }
            }
        }
        useDevice -> {
            if (binding == DeviceBinding.INVALIDATED) {
                ErrorBanner(Res.string.device_key_lost)
            } else {
                if (state.error == null) {
                    if (!available) NoticeCard(NoticeTone.WARNING, body = stringResource(Res.string.device_unavailable))
                    else if (!unlocking) NoticeCard(NoticeTone.INFO, body = stringResource(Res.string.verify_device))
                }
                ErrorBanner(state.error)
                Primary(if (unlocking) stringResource(Res.string.use_device) else action, state.busy) {
                    authorize(VaultAccess.Device(device))
                }
            }
        }
        else -> {
            if (mode.hasDevice && !available && state.error == null) {
                val hint = if (binding == DeviceBinding.INVALIDATED) Res.string.device_key_recoverable else Res.string.device_fallback
                NoticeCard(NoticeTone.WARNING, body = stringResource(hint))
            }
            val password = remember { TextFieldState() }
            SecureGroup(backdrop) {
                SecretInput(
                    stringResource(Res.string.password_label),
                    password,
                    !state.busy,
                    Modifier.focusRequester(passwordFocus),
                    imeAction = ImeAction.Done,
                )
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
    if (unlocking && mode != Protection.AUTOMATIC && state.unlockPromptPending &&
        !state.busy && LocalWindowInfo.current.isWindowFocused
    ) {
        LaunchedEffect(device, useDevice) {
            if (!state.takeUnlockPrompt()) return@LaunchedEffect
            if (!useDevice) passwordFocus.requestFocus()
            else if (available) authorize(VaultAccess.Device(device))
        }
    }
    if (available && mode.hasPassword) {
        TextButton(stringResource(if (useDevice) Res.string.use_password else Res.string.use_device), {
            state.error = null
            useDevice = !useDevice
        }, Modifier.fillMaxWidth(), enabled = !state.busy)
    }
}

@Composable
private fun SecureGroup(backdrop: LayerBackdrop?, content: @Composable ColumnScope.() -> Unit) {
    if (backdrop == null) {
        Card(Modifier.fillMaxWidth(), content = content)
        return
    }
    val squircle = isSquircleEnabled()
    val shape = remember(squircle) { GlassShape(24.dp, smoothing = if (squircle) 1f else 0f) }
    Column(Modifier.fillMaxWidth().glassPanel(
        backdrop = backdrop, shape = shape, material = GlassDialogDefaults.material(),
        stroke = GlassDialogDefaults.stroke(), shading = false,
        fallback = Modifier.clip(shape).background(MiuixTheme.colorScheme.surfaceContainer),
    ), content = content)
}
