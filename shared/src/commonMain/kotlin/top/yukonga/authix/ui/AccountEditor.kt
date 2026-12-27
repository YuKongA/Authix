package top.yukonga.authix.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.crypto.Algorithm
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun Choice(text: String, chosen: Boolean, action: () -> Unit) {
    TextButton(text, action, Modifier.semantics { selected = chosen }, minWidth = 60.dp, minHeight = 44.dp,
        insideMargin = PaddingValues(horizontal = 16.dp),
        colors = if (chosen) ButtonDefaults.textButtonColorsPrimary() else ButtonDefaults.textButtonColors())
}

@Composable
private fun Field(label: String, state: TextFieldState, numeric: Boolean = false) {
    TextField(state, Modifier.fillMaxWidth().semantics { contentDescription = label }, label = label,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false,
            keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text),
        lineLimits = TextFieldLineLimits.SingleLine)
}

@Composable
internal fun AccountEditor(state: AuthixState) {
    val original = state.accounts.firstOrNull { it.id == state.editing }
    val otp = original?.otp
    val issuer = remember { TextFieldState(otp?.issuer.orEmpty()) }
    val name = remember { TextFieldState(otp?.name.orEmpty()) }
    val secret = remember { TextFieldState() }
    val group = remember { TextFieldState(original?.group.orEmpty()) }
    val period = remember { TextFieldState((otp?.period ?: 30).toString()) }
    var algorithm by remember { mutableStateOf(otp?.algorithm ?: Algorithm.SHA1) }
    var digits by remember { mutableIntStateOf(otp?.digits ?: 6) }
    var deleting by remember { mutableStateOf(false) }
    Form(if (original == null) "手动添加" else "管理账户", state::back) {
        Field("服务名称（可选）", issuer)
        Field("账户名称", name)
        SecretField(if (original == null) "密钥（Base32）" else "新密钥（留空保留原密钥）", secret)
        Field("分组（可选）", group)
        SmallTitle("算法")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (a in Algorithm.entries) Choice(a.name, algorithm == a) { algorithm = a }
        }
        SmallTitle("验证码位数")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (n in listOf(6, 8)) Choice("$n 位", digits == n) { digits = n }
        }
        Field("周期（秒）", period, numeric = true)
        ErrorText(state.error)
        Primary("保存", state.busy) {
            val account = try {
                Account.manual(original, issuer.text.toString(), name.text.toString(), secret.text.toString(),
                    group.text.toString(), algorithm, digits, period.text.toString())
            } catch (e: IllegalArgumentException) {
                state.error = e.message
                return@Primary
            }
            state.update(if (original == null) state.accounts + account else state.accounts.map { if (it === original) account else it })
        }
        if (original != null) {
            TextButton("显示迁移二维码", { state.go(Page.QR_AUTH) }, Modifier.fillMaxWidth(), enabled = !state.busy)
            TextButton("删除账户", { deleting = true }, Modifier.fillMaxWidth(), enabled = !state.busy,
                colors = ButtonDefaults.textButtonColors(textColor = MiuixTheme.colorScheme.error))
            OverlayDialog(show = deleting, title = "删除这个账户？", onDismissRequest = { deleting = false },
                summary = "删除后将无法在这里生成验证码。请先确认有可用的备份或服务方恢复码。") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton("取消", { deleting = false }, Modifier.weight(1f))
                    TextButton("确认删除", {
                        deleting = false
                        state.update(state.accounts - original)
                    }, Modifier.weight(1f), enabled = deleting && !state.busy,
                        colors = ButtonDefaults.textButtonColorsPrimary(color = MiuixTheme.colorScheme.error))
                }
            }
        }
    }
}
