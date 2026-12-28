package top.yukonga.authix.ui.transfer

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.resources.*
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.ui.*
import top.yukonga.authix.ui.security.Authorization
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton

@Composable
internal fun BackupScreen(page: Page, state: AuthixState, device: DeviceUnlock, host: TransferHost) {
    val title = when (page) {
        Page.RESTORE -> Res.string.restore_backup
        Page.BACKUP_DONE -> Res.string.transfer_backup_verified
        else -> Res.string.encrypted_backup
    }
    Form(stringResource(title), state::back) {
        when (page) {
            Page.BACKUP_START -> {
                Text(stringResource(Res.string.transfer_backup_contents))
                Hint(stringResource(Res.string.transfer_backup_safety))
                ErrorText(state.error)
                Primary(stringResource(Res.string.transfer_choose_location), state.busy, host::createBackup)
            }
            Page.BACKUP_AUTH -> {
                Text(stringResource(Res.string.transfer_backup_next))
                Hint(stringResource(Res.string.transfer_backup_cancel_hint))
                Authorization(state, device, stringResource(Res.string.transfer_continue_backup), authorize = state::authorizeBackup)
            }
            Page.BACKUP_DONE -> {
                Text(stringResource(Res.string.transfer_backup_verified_hint))
                Primary(stringResource(Res.string.transfer_done), false, state::back)
            }
            Page.RESTORE -> {
                val password = remember { TextFieldState() }
                val focus = LocalFocusManager.current
                Text(stringResource(Res.string.transfer_restore_hint))
                Hint(stringResource(Res.string.transfer_preview_hint))
                SecretField(stringResource(Res.string.transfer_backup_password), password, !state.busy)
                ErrorText(state.error)
                Primary(stringResource(Res.string.transfer_preview_backup), state.busy) {
                    if (password.text.isEmpty()) state.error = Res.string.transfer_enter_backup_password
                    else {
                        focus.clearFocus()
                        state.restore(password.text.toString())
                    }
                }
            }
            Page.BACKUP_PASSWORD -> {
                val password = remember { TextFieldState() }
                val confirm = remember { TextFieldState() }
                Text(stringResource(Res.string.transfer_backup_password_hint))
                SecretField(stringResource(Res.string.transfer_backup_password), password, !state.busy)
                SecretField(stringResource(Res.string.transfer_confirm_backup_password), confirm, !state.busy)
                ErrorText(state.error)
                Primary(stringResource(Res.string.transfer_save_backup), state.busy) {
                    val value = password.text.toString()
                    state.error = passwordError(value, confirm.text.toString())
                    if (state.error == null) state.writeBackup(value)
                }
            }
            else -> error("Not a backup route")
        }
        if (page != Page.BACKUP_DONE) {
            TextButton(stringResource(Res.string.cancel), state::back, Modifier.fillMaxWidth(), enabled = !state.busy)
        }
    }
}

@Composable
internal fun ResumeFile(state: AuthixState) {
    val fresh = state.page == Page.CREATE
    val hint = when {
        state.waitingForAccounts -> Res.string.account_file_resume
        fresh -> Res.string.transfer_resume_restore_hint
        else -> Res.string.transfer_resume_file_hint
    }
    val action = if (fresh && !state.waitingForAccounts) Res.string.transfer_resume_restore else Res.string.transfer_resume_file
    Hint(stringResource(hint))
    Primary(stringResource(action), state.busy, state::continueFile)
    TextButton(stringResource(Res.string.cancel), state::cancelFile, Modifier.fillMaxWidth(), enabled = !state.busy)
}
