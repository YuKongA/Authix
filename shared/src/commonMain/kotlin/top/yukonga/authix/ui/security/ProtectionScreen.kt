package top.yukonga.authix.ui.security

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import top.yukonga.authix.security.DeviceBinding
import top.yukonga.authix.security.DeviceFailure
import top.yukonga.authix.security.DeviceUnlock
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
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ProtectionScreen(page: Page, state: AuthixState, device: DeviceUnlock) {
    val skip = remember { ModalFocus() }
    val restoring = page == Page.RESTORE_SETUP
    Form(if (restoring) "还原到本机" else "开启应用锁", state::back, skip.background()) {
        if (restoring) {
            val count = state.preview?.rows?.size ?: return@Form
            Text("已准备好还原 $count 个账户", style = MiuixTheme.textStyles.title4)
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
    var useDevice by remember(available) { mutableStateOf(available) }
    if (useDevice) {
        Hint("使用这台设备的指纹、锁屏密码、PIN 或图案，无需另设软件密码。移除系统锁屏可能导致无法解锁，请及时备份或补设软件密码。")
        ErrorText(state.error)
        Primary(if (page == Page.RESTORE_SETUP) "验证锁屏并还原" else "使用设备锁屏", state.busy) {
            state.setup(VaultAccess.Device(device))
        }
    } else {
        val password = remember { TextFieldState() }
        val confirm = remember { TextFieldState() }
        Hint(if (available) "请设置至少 8 个字符的软件密码，忘记后无法在线找回。"
            else "设备锁屏验证不可用。可设置至少 8 个字符的软件密码，忘记后无法在线找回。")
        SecureGroup(backdrop) {
            SecretInput("设置软件密码", password, !state.busy)
            Spacer(Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(1.dp).background(MiuixTheme.colorScheme.dividerLine))
            SecretInput("确认软件密码", confirm, !state.busy)
        }
        ErrorText(state.error)
        val action = when (page) {
            Page.RESTORE_SETUP -> "还原账户"
            Page.LOCK_SETUP -> "开启应用锁"
            else -> "创建保险库"
        }
        Primary(action, state.busy) {
            val value = password.text.toString()
            state.error = passwordError(value, confirm.text.toString())
            if (state.error == null) state.setup(VaultAccess.Password(value))
        }
    }
    if (available) {
        TextButton(if (useDevice) "改用软件密码" else "改用设备锁屏", {
            state.error = null
            useDevice = !useDevice
        }, Modifier.fillMaxWidth(), enabled = !state.busy)
    }
    if (page != Page.LOCK_SETUP) {
        TextButton("跳过应用锁", skip::open, Modifier.fillMaxWidth().focusRequester(skip.trigger), enabled = !state.busy)
        GlassDialog(
            show = skip.visible, backdrop = LocalPageBackdrop.current, title = "跳过应用锁？",
            summary = "账户密钥仍在本机加密保存，但任何能打开此应用的人都能查看验证码和导出账户。你可以稍后在设置中开启应用锁。",
            onDismissRequest = skip::dismiss,
            onDismissFinished = { skip.finishExit(returnFocus = state.page == page) },
        ) {
            skip.Panel {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassDialogButton(skip::dismiss, Modifier.weight(1f).focusRequester(skip.first), enabled = skip.visible) {
                        Text("取消", style = MiuixTheme.textStyles.button)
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
                        Text(if (page == Page.RESTORE_SETUP) "跳过并还原" else "确认跳过", style = MiuixTheme.textStyles.button)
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
    if (mode.hasDevice && binding == null && state.page == Page.LOCKED) {
        Hint("正在检查设备解锁…")
        return
    }
    val available = remember(device, mode, binding) {
        mode.hasDevice && binding != DeviceBinding.INVALIDATED && device.available
    }
    var useDevice by remember(mode, available) { mutableStateOf(available || mode == Protection.DEVICE) }
    when {
        mode == Protection.AUTOMATIC -> {
            if (state.page == Page.LOCKED) {
                ErrorText(state.error)
                if (state.error != null) Primary("重试", state.busy) { state.unlock(state.automatic) }
            } else {
                Hint("本机未开启应用锁，请确认是你本人操作。")
                ErrorText(state.error)
                Primary(action, state.busy) { authorize(state.automatic) }
            }
        }
        useDevice -> {
            if (binding == DeviceBinding.INVALIDATED) {
                ErrorText(DeviceFailure.Problem.INVALIDATED.description)
            } else {
                if (!available) Hint("设备解锁暂不可用，请检查系统锁屏后重试。")
                ErrorText(state.error)
                Primary("使用指纹或锁屏密码", state.busy) { authorize(VaultAccess.Device(device)) }
            }
        }
        else -> {
            val password = remember { TextFieldState() }
            SecureGroup(backdrop) { SecretInput("软件密码", password, !state.busy) }
            ErrorText(state.error)
            Primary(action, state.busy) {
                if (password.text.isEmpty()) state.error = "请输入软件密码。"
                else authorize(VaultAccess.Password(password.text.toString()))
            }
        }
    }
    if (available && mode.hasPassword) {
        TextButton(if (useDevice) "使用软件密码" else "使用指纹或锁屏密码", {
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
    val shape = remember { GlassShape(24.dp) }
    Column(Modifier.fillMaxWidth().glassPanel(
        backdrop = backdrop, shape = shape, material = GlassDialogDefaults.material(),
        stroke = GlassDialogDefaults.stroke(), shading = false,
        fallback = Modifier.clip(shape).background(MiuixTheme.colorScheme.surfaceContainer),
    ), content = content)
}
