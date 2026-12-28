package top.yukonga.authix.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.otp.InputFailure
import top.yukonga.authix.resources.*
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Owned by the unlocked session, never by a saved-state registry. */
internal class AccountDraft(val original: Account?) {
    private val otp = original?.otp
    val issuer = TextFieldState(otp?.issuer.orEmpty())
    val name = TextFieldState(otp?.name.orEmpty())
    val secret = TextFieldState()
    val group = TextFieldState(original?.group.orEmpty())
    val period = TextFieldState((otp?.period ?: 30).toString())
    var algorithm by mutableStateOf(otp?.algorithm ?: Algorithm.SHA1)
    var digits by mutableIntStateOf(otp?.digits ?: 6)

    fun account() = Account.manual(original, issuer.text.toString(), name.text.toString(), secret.text.toString(),
        group.text.toString(), algorithm, digits, period.text.toString())

    fun clear() {
        secret.clearText()
        issuer.clearText()
        name.clearText()
        group.clearText()
        period.clearText()
    }
}

@Composable
private fun Field(label: String, state: TextFieldState, enabled: Boolean, numeric: Boolean = false) {
    TextField(state, Modifier.fillMaxWidth().semantics { contentDescription = label }, label = label, enabled = enabled,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false,
            keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text),
        lineLimits = TextFieldLineLimits.SingleLine)
}

@Composable
internal fun AccountEditor(state: AuthixState) {
    val draft = state.draft ?: return
    val original = draft.original
    val enabled = !state.busy
    val delete = remember { ModalFocus() }
    val backdrop = LocalPageBackdrop.current
    val title = if (original == null) Res.string.account_manual_title else Res.string.account_manage
    Form(stringResource(title), state::back, delete.background(), PaddingValues(12.dp)) {
        Field(stringResource(Res.string.account_service), draft.issuer, enabled)
        Field(stringResource(Res.string.account_name), draft.name, enabled)
        SecretField(stringResource(if (original == null) Res.string.account_key else Res.string.account_new_key), draft.secret, enabled)
        Field(stringResource(Res.string.account_group), draft.group, enabled)
        PreferenceGroup(stringResource(Res.string.account_code_settings)) {
            GlassDropdownPreference(
                title = stringResource(Res.string.account_algorithm), items = remember { Algorithm.entries.map { it.name } },
                selectedIndex = draft.algorithm.ordinal, backdrop = backdrop, enabled = enabled,
                onSelectedIndexChange = { if (!state.busy) draft.algorithm = Algorithm.entries[it] },
            )
            GlassDropdownPreference(
                title = stringResource(Res.string.account_code_length),
                items = listOf(stringResource(Res.string.account_digits, 6), stringResource(Res.string.account_digits, 8)),
                selectedIndex = if (draft.digits == 6) 0 else 1, backdrop = backdrop, enabled = enabled,
                onSelectedIndexChange = { if (!state.busy) draft.digits = if (it == 0) 6 else 8 },
            )
        }
        Field(stringResource(Res.string.account_period), draft.period, enabled, numeric = true)
        ErrorText(state.error)
        Primary(stringResource(Res.string.save), state.busy) {
            val account = try {
                draft.account()
            } catch (failure: InputFailure) {
                state.error = failure.messageResource
                return@Primary
            }
            state.update(if (original == null) state.accounts + account else state.accounts.map { if (it === original) account else it })
        }
        if (original != null) {
            TextButton(stringResource(Res.string.account_transfer_qr), { state.go(Page.QR_AUTH) }, Modifier.fillMaxWidth(), enabled = !state.busy)
            TextButton(stringResource(Res.string.account_delete), delete::open, Modifier.fillMaxWidth().focusRequester(delete.trigger), enabled = !state.busy,
                colors = ButtonDefaults.textButtonColors(textColor = MiuixTheme.colorScheme.error))
        }
    }
    if (original != null) {
        GlassDialog(
            show = delete.visible, title = stringResource(Res.string.account_delete_title), backdrop = backdrop,
            onDismissRequest = delete::dismiss,
            onDismissFinished = { delete.finishExit(returnFocus = state.page == Page.EDIT) },
            summary = stringResource(Res.string.account_delete_warning),
        ) {
            delete.Panel {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassDialogButton(delete::dismiss, Modifier.weight(1f).focusRequester(delete.first), enabled = delete.visible) {
                        Text(stringResource(Res.string.cancel), style = MiuixTheme.textStyles.button)
                    }
                    GlassDialogButton(
                        onClick = {
                            if (delete.visible && !state.busy && state.page == Page.EDIT) {
                                delete.dismiss()
                                state.update(state.accounts - original)
                            }
                        },
                        modifier = Modifier.weight(1f).focusRequester(delete.last),
                        enabled = delete.visible && !state.busy,
                        role = GlassDialogButtonRole.Destructive,
                    ) { Text(stringResource(Res.string.account_delete_confirm), style = MiuixTheme.textStyles.button) }
                }
            }
        }
    }
}
