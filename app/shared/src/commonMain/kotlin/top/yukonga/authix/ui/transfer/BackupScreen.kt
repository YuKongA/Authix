package top.yukonga.authix.ui.transfer

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.resources.*
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.ui.*
import top.yukonga.authix.ui.security.Authorization
import top.yukonga.miuix.kmp.basic.ButtonDefaults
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
                NoticeCard(
                    tone = NoticeTone.INFO,
                    title = stringResource(Res.string.transfer_backup_contents),
                    body = stringResource(Res.string.transfer_backup_safety),
                )
                ErrorBanner(state.error)
                Primary(stringResource(Res.string.transfer_choose_location), state.busy, host::createBackup)
            }
            Page.BACKUP_AUTH -> {
                NoticeCard(
                    tone = NoticeTone.INFO,
                    title = stringResource(Res.string.transfer_backup_next),
                    body = stringResource(Res.string.transfer_backup_cancel_hint),
                )
                Authorization(state, device, stringResource(Res.string.transfer_continue_backup), authorize = state::authorizeBackup)
            }
            Page.BACKUP_DONE -> {
                StatusCard(
                    tone = NoticeTone.SUCCESS,
                    title = stringResource(Res.string.transfer_backup_verified),
                    body = stringResource(Res.string.transfer_backup_verified_hint),
                )
                Primary(stringResource(Res.string.transfer_done), false, state::back)
            }
            Page.RESTORE -> {
                val password = remember { TextFieldState() }
                val focus = LocalFocusManager.current
                NoticeCard(
                    tone = NoticeTone.INFO,
                    title = stringResource(Res.string.transfer_restore_hint),
                    body = stringResource(Res.string.transfer_preview_hint),
                )
                SecretField(stringResource(Res.string.transfer_backup_password), password, !state.busy)
                ErrorBanner(state.error)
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
                NoticeCard(NoticeTone.INFO, body = stringResource(Res.string.transfer_backup_password_hint))
                SecretCardGroup {
                    SecretInput(stringResource(Res.string.transfer_backup_password), password, !state.busy, imeAction = ImeAction.Next)
                    SecretInput(stringResource(Res.string.transfer_confirm_backup_password), confirm, !state.busy, imeAction = ImeAction.Done)
                }
                ErrorBanner(state.error)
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
internal fun ResumeFile(state: AuthixState, modifier: Modifier = Modifier) {
    val fresh = state.page == Page.CREATE
    val hint = when {
        state.waitingForAccounts -> Res.string.account_file_resume
        fresh -> Res.string.transfer_resume_restore_hint
        else -> Res.string.transfer_resume_file_hint
    }
    val action = if (fresh && !state.waitingForAccounts) Res.string.transfer_resume_restore else Res.string.transfer_resume_file
    NoticeCard(NoticeTone.INFO, modifier = modifier, body = stringResource(hint)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(stringResource(Res.string.cancel), state::cancelFile, Modifier.weight(1f), enabled = !state.busy)
            TextButton(
                text = stringResource(if (state.busy) Res.string.working else action),
                onClick = state::continueFile,
                modifier = Modifier.weight(1f),
                enabled = !state.busy,
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}
