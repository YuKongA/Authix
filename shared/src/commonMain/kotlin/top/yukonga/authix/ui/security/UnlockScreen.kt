package top.yukonga.authix.ui.security

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.resources.Res
import top.yukonga.authix.resources.app_name
import top.yukonga.authix.resources.mark
import top.yukonga.authix.security.DeviceBinding
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.ui.transfer.ResumeFile
import top.yukonga.authix.ui.*
import top.yukonga.authix.vault.Protection
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.squircle.isSquircleEnabled
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

@Composable
internal fun UnlockScreen(page: Page, state: AuthixState, device: DeviceUnlock, host: TransferHost) {
    val skip = remember { ModalFocus() }
    val colors = MiuixTheme.colorScheme
    val backdrop = if (LocalPageBackdrop.current != null) rememberLayerBackdrop() else null
    // Only the decorative background is sampled. The secure fields never sample themselves.
    Scaffold(modifier = skip.background(), contentWindowInsets = safeInsets()) { padding ->
        val recording = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier
        Box(Modifier.fillMaxSize().then(recording).background(Brush.verticalGradient(
            listOf(lerp(colors.surface, colors.primary, .16f), colors.surface, colors.surface),
        )))
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding().overScrollVertical(), Alignment.Center) {
            Column(
                Modifier.widthIn(max = 480.dp).fillMaxWidth()
                    .verticalScroll(rememberScrollState(), overscrollEffect = null).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Image(painterResource(Res.drawable.mark), null, Modifier.size(88.dp))
                Text(stringResource(Res.string.app_name), fontWeight = FontWeight.SemiBold, fontSize = 34.sp)
                if (page == Page.LOADING) {
                    ErrorText(state.error)
                    if (state.error != null) Primary("重试", state.busy, state::start)
                    return@Column
                }
                if (page == Page.CREATE) {
                    if (state.fileWaiting) ResumeFile(state)
                    else {
                        ProtectionOptions(page, state, device, skip, backdrop)
                        TextButton("从备份还原", host::openBackup, Modifier.fillMaxWidth(), enabled = !state.busy)
                    }
                } else {
                    Text("解锁保险库以查看验证码", style = MiuixTheme.textStyles.footnote1,
                        textAlign = TextAlign.Center, color = colors.onSurfaceVariantSummary)
                    Authorization(state, device, "解锁", backdrop, state::unlock)
                }
            }
        }
    }
}

private val delays = listOf(0L, 30_000L, 60_000L)
private val delayLabels = listOf("立即", "30 秒", "1 分钟")
private val modes = Appearance.entries.map { it.label }

@Composable
private fun DevicePreference(state: AuthixState, device: DeviceUnlock, configured: Boolean) {
    val available = remember(device) { device.available }
    val status = state.binding
    if (configured && status != DeviceBinding.READY) {
        val invalid = status == DeviceBinding.INVALIDATED
        val summary = when {
            status == null -> "正在检查设备密钥…"
            !invalid -> "系统验证暂不可用，仍可使用软件密码"
            !available -> "设备密钥已失效。请先在系统设置中启用锁屏，再回来重新绑定。"
            else -> "设备密钥已失效。请用软件密码和当前锁屏重新验证。"
        }
        ArrowPreference(if (invalid) "重新绑定设备解锁" else "设备解锁", summary = summary,
            enabled = invalid && available && !state.busy, onClick = { state.go(Page.ENABLE) })
        if (status != null) {
            ArrowPreference("移除设备解锁", summary = "保留软件密码", enabled = !state.busy,
                onClick = { state.disable(device) })
        }
    } else {
        SwitchPreference(configured && available, { if (it) state.go(Page.ENABLE) else state.disable(device) }, "设备解锁",
            summary = if (available) "指纹、强生物识别或系统锁屏密码" else "请先在系统设置中启用锁屏并确认可用",
            enabled = available && !state.busy)
    }
}

@Composable
internal fun SecurityScreen(page: Page, state: AuthixState, device: DeviceUnlock, host: TransferHost) {
    val mode = state.protection ?: return
    if (page == Page.SETTINGS) {
        val scene = LocalPageBackdrop.current
        val shaders = isRuntimeShaderSupported()
        Form("设置", state::back, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
            PreferenceGroup("安全") {
                if (mode == Protection.AUTOMATIC) {
                    ArrowPreference("开启应用锁", summary = "本机已加密，打开应用无需验证", onClick = { state.go(Page.LOCK_SETUP) })
                } else {
                    if (mode.hasPassword) {
                        DevicePreference(state, device, mode.hasDevice)
                    }
                    ArrowPreference(if (mode.hasPassword) "更改软件密码" else "设置备用软件密码",
                        summary = if (mode.hasPassword) null else "当前仅使用设备锁屏。移除锁屏前请先设置备用密码。",
                        onClick = { state.go(Page.PASSWORD) }, enabled = !state.busy)
                    GlassDropdownPreference(
                        title = "离开应用后自动锁定", items = delayLabels,
                        selectedIndex = delays.indexOf(state.timeout), backdrop = scene,
                        onSelectedIndexChange = { state.setLockDelay(delays[it]) },
                    )
                    ArrowPreference("立即锁定", onClick = state::lock)
                    ArrowPreference("关闭应用锁", onClick = { state.go(Page.REMOVE_LOCK) }, enabled = !state.busy)
                }
            }
            PreferenceGroup("数据管理") {
                ArrowPreference("导入备份", summary = "选择本地 .authix 文件", onClick = host::openBackup,
                    enabled = !state.busy && state.progress == null)
                ArrowPreference("加密备份", summary = "导出所有账户和分组", onClick = { state.go(Page.BACKUP_START) }, enabled = !state.busy)
            }
            PreferenceGroup("外观") {
                GlassDropdownPreference(
                    title = "颜色模式", items = modes, selectedIndex = state.appearance.ordinal,
                    onSelectedIndexChange = { state.theme(Appearance.entries[it]) }, backdrop = scene,
                )
                val unavailable = if (shaders) null else "当前设备不支持此效果"
                SwitchPreference(scene != null, state::changeBlur, "背景模糊", summary = unavailable, enabled = shaders)
                SwitchPreference(isSquircleEnabled(), state::changeCorners, "平滑圆角", summary = unavailable, enabled = shaders)
            }
            ErrorText(state.error)
        }
        return
    }
    if (page == Page.REMOVE_LOCK) {
        Form("关闭应用锁", state::back) {
            Hint("验证身份后，打开应用将不再需要密码。能打开本机的人都可以查看验证码和导出账户。密钥仍加密保存在本机。")
            if (mode != Protection.AUTOMATIC) {
                Authorization(state, device, "验证并关闭") { state.removeLock(it, device) }
            }
        }
        return
    }
    val enable = page == Page.ENABLE
    val current = remember { TextFieldState() }
    val new = remember { TextFieldState() }
    val confirm = remember { TextFieldState() }
    val title = when {
        enable -> if (mode.hasDevice) "重新绑定设备解锁" else "开启设备解锁"
        mode.hasPassword -> "更改软件密码"
        else -> "设置备用软件密码"
    }
    Form(title, state::back) {
        Hint(when {
            enable && mode.hasDevice -> "输入软件密码并验证当前系统锁屏，替换已失效的设备密钥。软件密码仍可用于解锁。"
            enable -> "先输入软件密码，然后完成系统验证。能通过这台设备锁屏验证的人也能打开保险库。"
            mode.hasPassword -> "新密码至少 8 个字符。已导出的备份口令不会改变。"
            else -> "设置至少 8 个字符的密码并验证设备锁屏。以后也能用这个密码解锁。"
        })
        if (mode.hasPassword) SecretField("当前软件密码", current, !state.busy)
        if (!enable) {
            SecretField("新软件密码", new, !state.busy)
            SecretField("确认软件密码", confirm, !state.busy)
        }
        ErrorText(state.error)
        Primary(if (enable || !mode.hasPassword) "继续验证" else "保存密码", state.busy) {
            val old = current.text.toString()
            if (mode.hasPassword && old.isEmpty()) state.error = "请输入当前软件密码。"
            else if (enable) state.enable(old, device)
            else {
                val value = new.text.toString()
                state.error = passwordError(value, confirm.text.toString())
                if (state.error == null) state.changePassword(old, value, device)
            }
        }
    }
}
