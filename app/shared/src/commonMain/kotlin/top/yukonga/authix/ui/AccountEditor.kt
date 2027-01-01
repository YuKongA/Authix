package top.yukonga.authix.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.otp.Base32
import top.yukonga.authix.otp.InputFailure
import top.yukonga.authix.otp.InputFailure.Reason
import top.yukonga.authix.resources.Res
import top.yukonga.authix.resources.account_algorithm
import top.yukonga.authix.resources.account_code_length
import top.yukonga.authix.resources.account_code_settings
import top.yukonga.authix.resources.account_delete
import top.yukonga.authix.resources.account_delete_confirm
import top.yukonga.authix.resources.account_delete_title
import top.yukonga.authix.resources.account_delete_warning
import top.yukonga.authix.resources.account_digits
import top.yukonga.authix.resources.account_group
import top.yukonga.authix.resources.account_info
import top.yukonga.authix.resources.account_keep_key_placeholder
import top.yukonga.authix.resources.account_key
import top.yukonga.authix.resources.account_key_hint
import top.yukonga.authix.resources.account_key_placeholder
import top.yukonga.authix.resources.account_manage
import top.yukonga.authix.resources.account_manual_title
import top.yukonga.authix.resources.account_name
import top.yukonga.authix.resources.account_new_key
import top.yukonga.authix.resources.account_optional
import top.yukonga.authix.resources.account_period
import top.yukonga.authix.resources.account_required
import top.yukonga.authix.resources.account_service
import top.yukonga.authix.resources.account_service_and_name
import top.yukonga.authix.resources.account_transfer_qr
import top.yukonga.authix.resources.cancel
import top.yukonga.authix.resources.save
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Owned by the unlocked session, never by a saved-state registry. */
internal class AccountDraft(val original: Account?, val revealSecret: Boolean = false) {
    private val otp = original?.otp
    val issuer = TextFieldState(otp?.issuer.orEmpty())
    val name = TextFieldState(otp?.name.orEmpty())
    val secret = TextFieldState(if (revealSecret && otp != null) Base32.encode(otp.secret) else "")
    val group = TextFieldState(original?.group.orEmpty())
    val period = TextFieldState((otp?.period ?: 30).toString())
    var algorithm by mutableStateOf(otp?.algorithm ?: Algorithm.SHA1)
    var digits by mutableIntStateOf(otp?.digits ?: 6)

    fun account() = Account.manual(
        original,
        issuer.text.toString(),
        name.text.toString(),
        secret.text.toString(),
        group.text.toString(),
        algorithm,
        digits,
        period.text.toString(),
    )

    fun clear() {
        secret.clearText()
        issuer.clearText()
        name.clearText()
        group.clearText()
        period.clearText()
    }
}

private class FieldIssue(val field: TextFieldState, val message: StringResource)

private data class EditorExitView(
    val hasOriginal: Boolean,
    val revealSecret: Boolean,
    val issuer: String,
    val name: String,
    val group: String,
    val period: String,
    val algorithm: Algorithm,
    val digits: Int,
)

private class EditorExitHolder(var value: EditorExitView? = null)

@Composable
internal fun AccountEditor(state: AuthixState) {
    val live = state.draft
    val exitView = remember { EditorExitHolder() }
    if (live != null) {
        exitView.value = EditorExitView(
            hasOriginal = live.original != null,
            revealSecret = live.revealSecret,
            issuer = live.issuer.text.toString(),
            name = live.name.text.toString(),
            group = live.group.text.toString(),
            period = live.period.text.toString(),
            algorithm = live.algorithm,
            digits = live.digits,
        )
    }
    val snapshot = exitView.value ?: return
    val issuerField = live?.issuer ?: remember(snapshot) { TextFieldState(snapshot.issuer) }
    val nameField = live?.name ?: remember(snapshot) { TextFieldState(snapshot.name) }
    val secretField = live?.secret ?: remember(snapshot) { TextFieldState() }
    val groupField = live?.group ?: remember(snapshot) { TextFieldState(snapshot.group) }
    val periodField = live?.period ?: remember(snapshot) { TextFieldState(snapshot.period) }
    val algorithm = live?.algorithm ?: snapshot.algorithm
    val digits = live?.digits ?: snapshot.digits
    val original = live?.original
    val hasOriginal = live?.let { it.original != null } ?: snapshot.hasOriginal
    val revealSecret = live?.revealSecret ?: snapshot.revealSecret
    val showPlainSecret = hasOriginal && revealSecret
    val enabled = live != null && !state.busy
    val delete = remember { ModalFocus() }
    val backdrop = LocalPageBackdrop.current
    val title = if (!hasOriginal) Res.string.account_manual_title else Res.string.account_manage
    var issue by remember(live) { mutableStateOf<FieldIssue?>(null) }

    fun errorFor(field: TextFieldState): StringResource? = issue?.takeIf { it.field == field }?.message

    Form(stringResource(title), modifier = delete.background(), onBack = state::back) {
        PreferenceGroup(stringResource(Res.string.account_info)) {
            EditRow(
                title = stringResource(Res.string.account_service),
                state = issuerField,
                enabled = enabled,
                hint = stringResource(Res.string.account_optional),
                error = errorFor(issuerField),
                onClearError = { issue = null },
            )
            EditRow(
                title = stringResource(Res.string.account_name),
                state = nameField,
                enabled = enabled,
                hint = stringResource(Res.string.account_required),
                error = errorFor(nameField),
                onClearError = { issue = null },
            )
            EditRow(
                title = stringResource(if (!hasOriginal || showPlainSecret) Res.string.account_key else Res.string.account_new_key),
                state = secretField,
                enabled = enabled,
                hint = stringResource(if (!hasOriginal) Res.string.account_key_placeholder else Res.string.account_keep_key_placeholder),
                summary = if (!hasOriginal) stringResource(Res.string.account_key_hint) else null,
                error = errorFor(secretField),
                secret = !showPlainSecret,
                onClearError = { issue = null },
            )
            EditRow(
                title = stringResource(Res.string.account_group),
                state = groupField,
                enabled = enabled,
                hint = stringResource(Res.string.account_optional),
                error = errorFor(groupField),
                onClearError = { issue = null },
            )
        }
        PreferenceGroup(stringResource(Res.string.account_code_settings)) {
            GlassDropdownPreference(
                title = stringResource(Res.string.account_algorithm),
                items = remember { Algorithm.entries.map { it.name } },
                selectedIndex = algorithm.ordinal,
                backdrop = backdrop,
                enabled = enabled,
                onSelectedIndexChange = { if (live != null && !state.busy) live.algorithm = Algorithm.entries[it] },
            )
            GlassDropdownPreference(
                title = stringResource(Res.string.account_code_length),
                items = listOf(stringResource(Res.string.account_digits, 6), stringResource(Res.string.account_digits, 8)),
                selectedIndex = if (digits == 6) 0 else 1,
                backdrop = backdrop,
                enabled = enabled,
                onSelectedIndexChange = { if (live != null && !state.busy) live.digits = if (it == 0) 6 else 8 },
            )
            EditRow(
                title = stringResource(Res.string.account_period),
                state = periodField,
                enabled = enabled,
                error = errorFor(periodField),
                numeric = true,
                imeAction = ImeAction.Done,
                onClearError = { issue = null },
            )
        }
        ErrorBanner(state.error)
        Primary(stringResource(Res.string.save), state.busy) {
            val draft = live ?: return@Primary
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
        if (hasOriginal) {
            TextButton(stringResource(Res.string.account_transfer_qr), { if (enabled) state.go(Page.QR_AUTH) }, Modifier.fillMaxWidth(), enabled = enabled)
            TextButton(
                stringResource(Res.string.account_delete),
                { if (enabled) delete.open() },
                Modifier.fillMaxWidth().focusRequester(delete.trigger),
                enabled = enabled,
                colors = ButtonDefaults.textButtonColors(textColor = MiuixTheme.colorScheme.error),
            )
        }
    }
    if (original != null) {
        GlassDialog(
            show = delete.visible,
            title = stringResource(Res.string.account_delete_title),
            backdrop = backdrop,
            onDismissRequest = delete::dismiss,
            onDismissFinished = { delete.finishExit(returnFocus = state.page == Page.EDIT) },
            summary = stringResource(Res.string.account_delete_warning),
        ) {
            delete.Panel {
                val otp = original.otp
                val name = if (otp.issuer.isEmpty()) otp.name else stringResource(Res.string.account_service_and_name, otp.issuer, otp.name)
                GlassCard(Modifier.fillMaxWidth().padding(bottom = 16.dp), insideMargin = PaddingValues(16.dp)) {
                    Text(name, fontWeight = FontWeight.Medium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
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
