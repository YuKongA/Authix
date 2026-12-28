package top.yukonga.authix.ui.transfer

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.resources.*
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.transfer.plain.AccountFormat
import top.yukonga.authix.ui.*
import top.yukonga.authix.ui.security.Authorization
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun AccountExportScreen(page: Page, state: AuthixState, device: DeviceUnlock, host: TransferHost) {
    val title = if (page == Page.EXPORT_DONE) Res.string.account_file_exported else Res.string.account_file_export
    Form(stringResource(title), state::back) {
        when (page) {
            Page.EXPORT_START -> {
                Text(stringResource(Res.string.account_file_warning))
                Hint(stringResource(Res.string.account_file_safety))
                ErrorText(state.error)
                PreferenceGroup(stringResource(Res.string.account_file_format)) {
                    ArrowPreference(stringResource(Res.string.account_file_json),
                        summary = stringResource(Res.string.account_file_json_hint),
                        enabled = !state.busy, onClick = { host.createAccounts(AccountFormat.JSON) })
                    ArrowPreference(stringResource(Res.string.account_file_csv),
                        summary = stringResource(Res.string.account_file_csv_hint),
                        enabled = !state.busy, onClick = { host.createAccounts(AccountFormat.CSV) })
                    ArrowPreference(stringResource(Res.string.account_file_txt),
                        summary = stringResource(Res.string.account_file_txt_hint),
                        enabled = !state.busy, onClick = { host.createAccounts(AccountFormat.TXT) })
                }
            }
            Page.EXPORT_AUTH -> {
                val format = state.exportFormat ?: return@Form
                val count = state.accounts.size
                var confirmed by remember { mutableStateOf(false) }
                Text(pluralStringResource(Res.plurals.account_file_confirm, count, count, format.name), style = MiuixTheme.textStyles.title4)
                Text(stringResource(Res.string.account_file_warning))
                Card(Modifier.fillMaxWidth()) {
                    CheckboxPreference(title = stringResource(Res.string.account_file_acknowledge),
                        checked = confirmed, enabled = !state.busy, onCheckedChange = { confirmed = it })
                }
                if (confirmed) {
                    Authorization(state, device, stringResource(Res.string.account_file_write_action, format.name), authorize = state::exportAccounts)
                }
            }
            Page.EXPORT_DONE -> {
                Text(stringResource(Res.string.account_file_finished))
                Primary(stringResource(Res.string.transfer_done), false, state::back)
            }
            else -> error("Not an account export route")
        }
        if (page != Page.EXPORT_DONE) {
            TextButton(stringResource(Res.string.cancel), state::back, Modifier.fillMaxWidth(), enabled = !state.busy)
        }
    }
}
