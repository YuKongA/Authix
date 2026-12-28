package top.yukonga.authix.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.otp.Base32
import top.yukonga.authix.otp.InputFailure
import top.yukonga.authix.otp.InputFailure.Reason
import top.yukonga.authix.resources.*
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.max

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
private fun EditRow(
    title: String,
    state: TextFieldState,
    enabled: Boolean,
    hint: String = "",
    summary: String? = null,
    error: StringResource? = null,
    secret: Boolean = false,
    numeric: Boolean = false,
    imeAction: ImeAction = ImeAction.Next,
    onClearError: () -> Unit = {},
) {
    val colors = MiuixTheme.colorScheme
    val focusRequester = remember { FocusRequester() }
    val notice = remember { BringIntoViewRequester() }
    val hasError = error != null
    if (hasError) {
        LaunchedEffect(error) { notice.bringIntoView() }
        LaunchedEffect(error) {
            snapshotFlow { state.text }.drop(1).first()
            onClearError()
        }
    }
    val titleColor = if (enabled) colors.onSurface else colors.disabledOnSecondaryVariant
    val valueColor = when {
        hasError -> colors.error
        enabled -> colors.onSurface
        else -> colors.disabledOnSecondaryVariant
    }
    val placeholderColor = if (enabled) colors.onSurfaceVariantActions else colors.disabledOnSecondaryVariant
    val textStyle = MiuixTheme.textStyles.main.copy(textAlign = TextAlign.End, color = valueColor)
    val keyboardOptions = KeyboardOptions(
        autoCorrectEnabled = false,
        keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text,
        imeAction = imeAction,
    )
    val fieldModifier = Modifier
        .fillMaxWidth()
        .focusRequester(focusRequester)
        .semantics {
            contentDescription = title
            onClick {
                if (enabled) focusRequester.requestFocus()
                true
            }
        }

    Column(
        modifier = Modifier
            .bringIntoViewRequester(notice)
            .fillMaxWidth()
            .clickable(enabled = enabled, indication = null, interactionSource = null) {
                focusRequester.requestFocus()
            }
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Layout(
            content = {
                Text(
                    text = title,
                    fontSize = MiuixTheme.textStyles.headline1.fontSize,
                    fontWeight = FontWeight.Medium,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (secret) {
                    BasicSecureTextField(
                        state = state,
                        modifier = fieldModifier,
                        enabled = enabled,
                        textStyle = textStyle,
                        keyboardOptions = keyboardOptions,
                        cursorBrush = SolidColor(colors.primary),
                        decorator = { inner ->
                            Box(Modifier.fillMaxWidth(), Alignment.CenterEnd) {
                                if (state.text.isEmpty() && hint.isNotEmpty()) {
                                    Text(hint, color = placeholderColor, style = MiuixTheme.textStyles.main,
                                        textAlign = TextAlign.End, maxLines = 1, softWrap = false)
                                }
                                inner()
                            }
                        },
                    )
                } else {
                    BasicTextField(
                        state = state,
                        modifier = fieldModifier,
                        enabled = enabled,
                        textStyle = textStyle,
                        keyboardOptions = keyboardOptions,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        cursorBrush = SolidColor(colors.primary),
                        decorator = { inner ->
                            Box(Modifier.fillMaxWidth(), Alignment.CenterEnd) {
                                if (state.text.isEmpty() && hint.isNotEmpty()) {
                                    Text(hint, color = placeholderColor, style = MiuixTheme.textStyles.main,
                                        textAlign = TextAlign.End, maxLines = 1, softWrap = false)
                                }
                                inner()
                            }
                        },
                    )
                }
            },
        ) { measurables, constraints ->
            val leftConstraints = constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth / 2)
            val titlePlaceable = measurables[0].measure(leftConstraints)
            val gap = 16.dp.roundToPx()
            val rightWidth = (constraints.maxWidth - titlePlaceable.width - gap).coerceAtLeast(0)
            val inputPlaceable = measurables[1].measure(constraints.copy(minWidth = rightWidth, maxWidth = rightWidth))
            val height = max(titlePlaceable.height, inputPlaceable.height)
            layout(constraints.maxWidth, height) {
                titlePlaceable.placeRelative(0, (height - titlePlaceable.height) / 2)
                inputPlaceable.placeRelative(constraints.maxWidth - inputPlaceable.width, (height - inputPlaceable.height) / 2)
            }
        }
        if (error != null) {
            InlineError(error, Modifier.padding(top = 6.dp))
        } else if (summary != null) {
            Text(
                text = summary,
                modifier = Modifier.padding(top = 4.dp),
                style = MiuixTheme.textStyles.body2,
                color = if (enabled) colors.onSurfaceVariantSummary else colors.disabledOnSecondaryVariant,
            )
        }
    }
}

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

    Form(stringResource(title), state::back, delete.background()) {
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
            TextButton(stringResource(Res.string.account_delete), { if (enabled) delete.open() }, Modifier.fillMaxWidth().focusRequester(delete.trigger), enabled = enabled,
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
