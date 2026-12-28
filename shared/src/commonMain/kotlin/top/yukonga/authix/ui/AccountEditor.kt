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
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.crypto.Algorithm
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
    Form(if (original == null) "手动添加" else "管理账户", state::back, delete.background(), PaddingValues(12.dp)) {
        Field("服务名称（可选）", draft.issuer, enabled)
        Field("账户名称", draft.name, enabled)
        SecretField(if (original == null) "密钥（Base32）" else "新密钥（留空保留原密钥）", draft.secret, enabled)
        Field("分组（可选）", draft.group, enabled)
        PreferenceGroup("验证码参数") {
            GlassDropdownPreference(
                title = "算法", items = remember { Algorithm.entries.map { it.name } },
                selectedIndex = draft.algorithm.ordinal, backdrop = backdrop, enabled = enabled,
                onSelectedIndexChange = { if (!state.busy) draft.algorithm = Algorithm.entries[it] },
            )
            GlassDropdownPreference(
                title = "验证码位数", items = listOf("6 位", "8 位"),
                selectedIndex = if (draft.digits == 6) 0 else 1, backdrop = backdrop, enabled = enabled,
                onSelectedIndexChange = { if (!state.busy) draft.digits = if (it == 0) 6 else 8 },
            )
        }
        Field("周期（秒）", draft.period, enabled, numeric = true)
        ErrorText(state.error)
        Primary("保存", state.busy) {
            val account = try {
                draft.account()
            } catch (e: IllegalArgumentException) {
                state.error = e.message
                return@Primary
            }
            state.update(if (original == null) state.accounts + account else state.accounts.map { if (it === original) account else it })
        }
        if (original != null) {
            TextButton("显示迁移二维码", { state.go(Page.QR_AUTH) }, Modifier.fillMaxWidth(), enabled = !state.busy)
            TextButton("删除账户", delete::open, Modifier.fillMaxWidth().focusRequester(delete.trigger), enabled = !state.busy,
                colors = ButtonDefaults.textButtonColors(textColor = MiuixTheme.colorScheme.error))
        }
    }
    if (original != null) {
        GlassDialog(
            show = delete.visible, title = "删除这个账户？", backdrop = backdrop,
            onDismissRequest = delete::dismiss,
            onDismissFinished = { delete.finishExit(returnFocus = state.page == Page.EDIT) },
            summary = "删除后将无法在这里生成验证码。请先确认有可用的备份或服务方恢复码。",
        ) {
            delete.Panel {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassDialogButton(delete::dismiss, Modifier.weight(1f).focusRequester(delete.first), enabled = delete.visible) {
                        Text("取消", style = MiuixTheme.textStyles.button)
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
                    ) { Text("确认删除", style = MiuixTheme.textStyles.button) }
                }
            }
        }
    }
}
