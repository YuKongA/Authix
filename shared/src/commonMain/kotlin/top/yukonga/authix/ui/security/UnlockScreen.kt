package top.yukonga.authix.ui.security

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.resources.Res
import top.yukonga.authix.resources.app_name
import top.yukonga.authix.resources.mark
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.ui.transfer.ResumeFile
import top.yukonga.authix.ui.*
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun UnlockScreen(state: AuthixState, device: DeviceUnlock, host: TransferHost) {
    val password = remember(state.page) { TextFieldState() }
    val confirm = remember(state.page) { TextFieldState() }
    Scaffold { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(), Alignment.Center) {
            Column(
                Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Image(painterResource(Res.drawable.mark), null, Modifier.size(88.dp))
                Text(stringResource(Res.string.app_name), fontWeight = FontWeight.SemiBold, fontSize = 34.sp)
                if (state.page == Page.LOADING) {
                    ErrorText(state.error)
                    if (state.error != null) Primary("重试", state.busy, state::start)
                    return@Column
                }
                val creating = state.page == Page.CREATE
                Hint(if (creating) "验证码只保存在这台设备上。设置至少 8 个字符的主密码，忘记后无法在线找回。" else "解锁保险库以查看验证码")
                Spacer(Modifier.height(8.dp))
                SecretField(if (creating) "设置主密码" else "主密码", password, !state.busy)
                if (creating) SecretField("确认主密码", confirm, !state.busy)
                ErrorText(state.error)
                Primary(if (creating) "创建保险库" else "解锁", state.busy) {
                    val value = password.text.toString()
                    if (creating) {
                        state.error = passwordError(value, confirm.text.toString())
                        if (state.error == null) state.create(value)
                    } else if (value.isEmpty()) state.error = "请输入主密码。"
                    else state.unlock(value, null)
                }
                if (creating) {
                    if (state.fileWaiting) ResumeFile(state)
                    else TextButton("从备份恢复", host::openBackup, Modifier.fillMaxWidth(), enabled = !state.busy)
                }
                if (!creating && state.quick) {
                    TextButton("使用指纹或锁屏密码", { state.unlock("", device) }, Modifier.fillMaxWidth(), enabled = !state.busy)
                }
            }
        }
    }
}

@Composable
internal fun SecurityScreen(state: AuthixState, device: DeviceUnlock, host: TransferHost) {
    if (state.page == Page.SETTINGS) {
        Form("设置", state::back) {
            SmallTitle("安全")
            Card {
                SwitchPreference(state.quick, { if (it) state.go(Page.ENABLE) else state.disable(device) }, "快捷解锁",
                    summary = "指纹、强生物识别或系统锁屏密码", enabled = !state.busy)
                ArrowPreference("更改主密码", onClick = { state.go(Page.PASSWORD) }, enabled = !state.busy)
                ArrowPreference("立即锁定", onClick = state::lock)
            }
            SmallTitle("离开应用后自动锁定")
            Card {
                for ((millis, label) in listOf(0L to "立即", 30_000L to "30 秒", 60_000L to "1 分钟")) {
                    RadioButtonPreference(label, state.timeout == millis, { state.setLockDelay(millis) })
                }
            }
            SmallTitle("数据管理")
            Card {
                ArrowPreference("导入备份", summary = "选择本地 .authix 文件", onClick = host::openBackup,
                    enabled = !state.busy && state.progress == null)
                ArrowPreference("加密备份", summary = "导出所有账户和分组", onClick = { state.go(Page.BACKUP_START) }, enabled = !state.busy)
            }
            SmallTitle("外观")
            Card {
                Appearance.entries.forEach { mode ->
                    RadioButtonPreference(mode.label, state.appearance == mode, { state.theme(mode) })
                }
            }
            ErrorText(state.error)
        }
        return
    }
    val enable = state.page == Page.ENABLE
    val current = remember { TextFieldState() }
    val new = remember { TextFieldState() }
    val confirm = remember { TextFieldState() }
    Form(if (enable) "开启快捷解锁" else "更改主密码", state::back) {
        Hint(if (enable) "先输入主密码，然后完成系统验证。能通过这台设备锁屏验证的人也能打开保险库。" else "新主密码至少 8 个字符。已导出的备份口令不会改变。")
        SecretField("当前主密码", current, !state.busy)
        if (!enable) {
            SecretField("新主密码", new, !state.busy)
            SecretField("确认新主密码", confirm, !state.busy)
        }
        ErrorText(state.error)
        Primary(if (enable) "继续验证" else "更改主密码", state.busy) {
            val old = current.text.toString()
            if (old.isEmpty()) state.error = "请输入当前主密码。"
            else if (enable) state.enable(old, device)
            else {
                val value = new.text.toString()
                state.error = passwordError(value, confirm.text.toString())
                if (state.error == null) state.changePassword(old, value)
            }
        }
    }
}
