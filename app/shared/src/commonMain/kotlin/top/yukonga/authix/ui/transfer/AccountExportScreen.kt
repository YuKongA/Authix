package top.yukonga.authix.ui.transfer

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.resources.Res
import top.yukonga.authix.resources.account_file_acknowledge
import top.yukonga.authix.resources.account_file_confirm
import top.yukonga.authix.resources.account_file_csv
import top.yukonga.authix.resources.account_file_csv_hint
import top.yukonga.authix.resources.account_file_export
import top.yukonga.authix.resources.account_file_exported
import top.yukonga.authix.resources.account_file_finished
import top.yukonga.authix.resources.account_file_format
import top.yukonga.authix.resources.account_file_json
import top.yukonga.authix.resources.account_file_json_hint
import top.yukonga.authix.resources.account_file_safety
import top.yukonga.authix.resources.account_file_txt
import top.yukonga.authix.resources.account_file_txt_hint
import top.yukonga.authix.resources.account_file_warning
import top.yukonga.authix.resources.account_file_write_action
import top.yukonga.authix.resources.cancel
import top.yukonga.authix.resources.transfer_done
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.transfer.plain.AccountFormat
import top.yukonga.authix.ui.AnimatedNoticeVisibility
import top.yukonga.authix.ui.AuthixState
import top.yukonga.authix.ui.ErrorBanner
import top.yukonga.authix.ui.Form
import top.yukonga.authix.ui.NoticeCard
import top.yukonga.authix.ui.NoticeTone
import top.yukonga.authix.ui.Page
import top.yukonga.authix.ui.PreferenceGroup
import top.yukonga.authix.ui.Primary
import top.yukonga.authix.ui.SmoothSpacedColumn
import top.yukonga.authix.ui.StatusCard
import top.yukonga.authix.ui.security.Authorization
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.CheckboxPreference

@Composable
internal fun AccountExportScreen(page: Page, state: AuthixState, device: DeviceUnlock, host: TransferHost) {
    val title = if (page == Page.EXPORT_DONE) Res.string.account_file_exported else Res.string.account_file_export
    Form(stringResource(title), onBack = state::back) {
        when (page) {
            Page.EXPORT_START -> {
                NoticeCard(
                    tone = NoticeTone.WARNING,
                    title = stringResource(Res.string.account_file_warning),
                    body = stringResource(Res.string.account_file_safety),
                )
                ErrorBanner(state.error)
                PreferenceGroup(stringResource(Res.string.account_file_format)) {
                    ArrowPreference(
                        stringResource(Res.string.account_file_json),
                        summary = stringResource(Res.string.account_file_json_hint),
                        enabled = !state.busy,
                        onClick = { host.createAccounts(AccountFormat.JSON) },
                    )
                    ArrowPreference(
                        stringResource(Res.string.account_file_csv),
                        summary = stringResource(Res.string.account_file_csv_hint),
                        enabled = !state.busy,
                        onClick = { host.createAccounts(AccountFormat.CSV) },
                    )
                    ArrowPreference(
                        stringResource(Res.string.account_file_txt),
                        summary = stringResource(Res.string.account_file_txt_hint),
                        enabled = !state.busy,
                        onClick = { host.createAccounts(AccountFormat.TXT) },
                    )
                }
            }

            Page.EXPORT_AUTH -> {
                val format = state.exportFormat ?: return@Form
                val count = state.accounts.size
                var confirmed by remember { mutableStateOf(false) }
                NoticeCard(
                    tone = NoticeTone.WARNING,
                    title = pluralStringResource(Res.plurals.account_file_confirm, count, count, format.name),
                    body = stringResource(Res.string.account_file_warning),
                )
                Card(Modifier.fillMaxWidth()) {
                    CheckboxPreference(
                        title = stringResource(Res.string.account_file_acknowledge),
                        checked = confirmed,
                        enabled = !state.busy,
                        onCheckedChange = { confirmed = it },
                    )
                }
                AnimatedNoticeVisibility(visible = confirmed, label = "ExportAuthorization") {
                    SmoothSpacedColumn(spacing = 12.dp, modifier = Modifier.fillMaxWidth()) {
                        Authorization(state, device, stringResource(Res.string.account_file_write_action, format.name), authorize = state::exportAccounts)
                    }
                }
            }

            Page.EXPORT_DONE -> {
                StatusCard(
                    tone = NoticeTone.SUCCESS,
                    title = stringResource(Res.string.account_file_exported),
                    body = stringResource(Res.string.account_file_finished),
                )
                Primary(stringResource(Res.string.transfer_done), false, state::back)
            }

            else -> error("Not an account export route")
        }
        if (page != Page.EXPORT_DONE) {
            TextButton(stringResource(Res.string.cancel), state::back, Modifier.fillMaxWidth(), enabled = !state.busy)
        }
    }
}
