package top.yukonga.authix.ui.transfer

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.ui.*
import top.yukonga.miuix.kmp.basic.TextButton

@Composable
internal fun BackupScreen(state: AuthixState, device: DeviceUnlock, host: TransferHost) {
    val title = when (state.page) {
        Page.RESTORE -> "打开加密备份"
        Page.NEW_MASTER -> "设置新主密码"
        Page.BACKUP_DONE -> "备份已验证"
        else -> "加密备份"
    }
    Form(title, state::back) {
        when (state.page) {
            Page.BACKUP_START -> {
                Hint("会备份所有账户、分组和排序，不包含主密码和设备解锁设置。请选择本地目录；第三方文件服务可能会同步文件。")
                Hint("请妥善保存备份和独立的备份口令。若忘记口令，Authix 无法找回。")
                ErrorText(state.error)
                Primary("选择保存位置", state.busy, host::createBackup)
            }
            Page.BACKUP_AUTH -> {
                Hint("导出前需要重新验证身份。取消后，所选目录可能留下空文件。")
                Authorization(state, device, state::authorizeBackup)
            }
            Page.BACKUP_DONE -> {
                Hint("已回读文件并确认内容完整。请将备份和备份口令分开存放。")
                Primary("完成", false, state::back)
            }
            Page.RESTORE -> {
                val password = remember { TextFieldState() }
                Hint("输入导出这个文件时设置的备份口令，而不是旧设备的锁屏密码。")
                SecretField("备份口令", password, !state.busy)
                ErrorText(state.error)
                Primary("预览备份", state.busy) {
                    if (password.text.isEmpty()) state.error = "请输入备份口令。"
                    else state.restore(password.text.toString())
                }
            }
            Page.NEW_MASTER, Page.BACKUP_PASSWORD -> {
                val fresh = state.page == Page.NEW_MASTER
                val password = remember { TextFieldState() }
                val confirm = remember { TextFieldState() }
                Hint(if (fresh) "为此设备设置新的主密码，至少 8 个字符。恢复后可重新开启快捷解锁。"
                    else "为这个文件设置独立的备份口令，至少 8 个字符。请不要使用主密码。")
                SecretField(if (fresh) "设置主密码" else "设置备份口令", password, !state.busy)
                SecretField(if (fresh) "确认主密码" else "确认备份口令", confirm, !state.busy)
                ErrorText(state.error)
                Primary(if (fresh) "恢复并创建保险库" else "保存加密备份", state.busy) {
                    val value = password.text.toString()
                    state.error = passwordError(value, confirm.text.toString())
                    if (state.error == null) {
                        if (fresh) state.createRestored(value) else state.writeBackup(value)
                    }
                }
            }
            else -> error("Not a backup route")
        }
        if (state.page != Page.BACKUP_DONE) {
            TextButton("取消", state::back, Modifier.fillMaxWidth(), enabled = !state.busy)
        }
    }
}

@Composable
internal fun ResumeFile(state: AuthixState) {
    Hint("选择文件时保险库已锁定。要继续处理刚才选择的文件吗？")
    Primary("继续处理文件", state.busy, state::continueFile)
    TextButton("取消", state::cancelFile, Modifier.fillMaxWidth())
}
