package top.yukonga.authix.ui.transfer

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.ui.*
import top.yukonga.authix.ui.security.Authorization
import top.yukonga.miuix.kmp.basic.TextButton

@Composable
internal fun BackupScreen(page: Page, state: AuthixState, device: DeviceUnlock, host: TransferHost) {
    val title = when (page) {
        Page.RESTORE -> "从备份还原"
        Page.BACKUP_DONE -> "备份已验证"
        else -> "加密备份"
    }
    Form(title, state::back) {
        when (page) {
            Page.BACKUP_START -> {
                Hint("会备份所有账户、分组和排序，不包含本机解锁方式。请选择本地目录；第三方文件服务可能会同步文件。")
                Hint("请妥善保存备份和独立的备份口令。若忘记口令，Authix 无法找回。")
                ErrorText(state.error)
                Primary("选择保存位置", state.busy, host::createBackup)
            }
            Page.BACKUP_AUTH -> {
                Hint("取消后，所选目录可能留下空文件。")
                Authorization(state, device, "继续备份", authorize = state::authorizeBackup)
            }
            Page.BACKUP_DONE -> {
                Hint("已回读文件并确认内容完整。请将备份和备份口令分开存放。")
                Primary("完成", false, state::back)
            }
            Page.RESTORE -> {
                val password = remember { TextFieldState() }
                val focus = LocalFocusManager.current
                Hint("请输入导出 .authix 文件时设置的备份口令，无需旧设备的锁屏密码。预览不会更改本机数据。")
                SecretField("备份口令", password, !state.busy)
                ErrorText(state.error)
                Primary("预览备份", state.busy) {
                    if (password.text.isEmpty()) state.error = "请输入备份口令。"
                    else {
                        focus.clearFocus()
                        state.restore(password.text.toString())
                    }
                }
            }
            Page.BACKUP_PASSWORD -> {
                val password = remember { TextFieldState() }
                val confirm = remember { TextFieldState() }
                Hint("为备份文件设置独立口令，至少 8 个字符。换机还原时需要此口令。")
                SecretField("设置备份口令", password, !state.busy)
                SecretField("确认备份口令", confirm, !state.busy)
                ErrorText(state.error)
                Primary("保存加密备份", state.busy) {
                    val value = password.text.toString()
                    state.error = passwordError(value, confirm.text.toString())
                    if (state.error == null) state.writeBackup(value)
                }
            }
            else -> error("Not a backup route")
        }
        if (page != Page.BACKUP_DONE) {
            TextButton("取消", state::back, Modifier.fillMaxWidth(), enabled = !state.busy)
        }
    }
}

@Composable
internal fun ResumeFile(state: AuthixState) {
    val fresh = state.page == Page.CREATE
    Hint(if (fresh) "已选择备份文件。继续还原后，输入备份口令即可预览账户。"
        else "保险库已重新打开。要继续处理刚才选择的文件吗？")
    Primary(if (fresh) "继续还原" else "继续处理文件", state.busy, state::continueFile)
    TextButton("取消", state::cancelFile, Modifier.fillMaxWidth(), enabled = !state.busy)
}
