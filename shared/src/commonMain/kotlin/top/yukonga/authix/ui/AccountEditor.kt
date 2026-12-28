package top.yukonga.authix.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.otp.InputFailure
import top.yukonga.authix.otp.InputFailure.Reason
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

private class FieldIssue(val field: TextFieldState, val message: StringResource)

@Composable
internal fun AccountEditor(state: AuthixState) {
    val draft = state.draft ?: return
    val original = draft.original
    val enabled = !state.busy
    val delete = remember { ModalFocus() }
    val backdrop = LocalPageBackdrop.current
    val title = if (original == null) Res.string.account_manual_title else Res.string.account_manage
    var issue by remember(draft) { mutableStateOf<FieldIssue?>(null) }

    @Composable
    fun Input(field: TextFieldState, hint: StringResource? = null, content: @Composable () -> Unit) {
        val error = issue?.takeIf { it.field == field }
        val notice = remember { BringIntoViewRequester() }
        Column(Modifier.bringIntoViewRequester(notice), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            content()
            if (error != null || hint != null) Box(Modifier.padding(horizontal = 16.dp)) {
                if (error != null) ErrorText(error.message) else if (hint != null) Hint(stringResource(hint))
            }
        }
        if (error != null) {
            LaunchedEffect(error) { notice.bringIntoView() }
            LaunchedEffect(error) {
                snapshotFlow { field.text }.drop(1).first()
                issue = null
            }
        }
    }

    Form(stringResource(title), state::back, delete.background(), PaddingValues(12.dp)) {
        Input(draft.issuer) { Field(stringResource(Res.string.account_service), draft.issuer, enabled) }
        Input(draft.name) { Field(stringResource(Res.string.account_name), draft.name, enabled) }
        Input(draft.secret, if (original == null) Res.string.account_key_hint else Res.string.account_keep_key) {
            SecretField(stringResource(if (original == null) Res.string.account_key else Res.string.account_new_key), draft.secret, enabled)
        }
        Input(draft.group) { Field(stringResource(Res.string.account_group), draft.group, enabled) }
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
        Input(draft.period) { Field(stringResource(Res.string.account_period), draft.period, enabled, numeric = true) }
        ErrorText(state.error)
        Primary(stringResource(Res.string.save), state.busy) {
            state.error = null
            issue = null
            val account = try {
                draft.account()
            } catch (failure: InputFailure) {
                val field = when (failure.reason) {
                    Reason.INVALID_PERIOD -> draft.period
                    Reason.INVALID_GROUP -> draft.group
                    Reason.ACCOUNT_REQUIRED -> draft.name
                    Reason.NAME_TOO_LONG -> if (draft.issuer.text.trim().length > 512) draft.issuer else draft.name
                    Reason.NAME_CONTROL_CHARACTER -> if (draft.issuer.text.trim().any(Char::isISOControl)) draft.issuer else draft.name
                    Reason.KEY_REQUIRED, Reason.KEY_TOO_LONG, Reason.INVALID_BASE32, Reason.INVALID_KEY_LENGTH -> draft.secret
                    else -> null
                }
                if (field != null) issue = FieldIssue(field, failure.messageResource) else state.error = failure.messageResource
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
                val otp = original.otp
                val name = if (otp.issuer.isEmpty()) otp.name else stringResource(Res.string.account_service_and_name, otp.issuer, otp.name)
                Text(name, Modifier.padding(bottom = 16.dp), fontWeight = FontWeight.Medium, maxLines = 3, overflow = TextOverflow.Ellipsis)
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
