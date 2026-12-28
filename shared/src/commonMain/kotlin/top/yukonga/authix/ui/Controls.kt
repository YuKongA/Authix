package top.yukonga.authix.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.accounts.AccountCodec
import top.yukonga.authix.resources.*
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun Form(
    title: String,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    val bar = MiuixScrollBehavior()
    GlassPage(title, scroll.canScrollBackward, modifier, onBack, scroll = bar) { insets ->
        Column(
            Modifier.widthIn(max = 600.dp).fillMaxSize().consumeWindowInsets(insets)
                .imePadding().pageScroll(bar).verticalScroll(scroll, overscrollEffect = null)
                .padding(insets).padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp), content = content,
        )
    }
}

@Composable
internal fun PreferenceGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    // The form supplies the outer 12 dp. Keep the title and its card in one spacing slot.
    Column {
        SmallTitle(title, insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp))
        Card(content = content)
    }
}

@Composable
internal fun SecretField(label: String, state: TextFieldState, enabled: Boolean = true) {
    Card(Modifier.fillMaxWidth()) { SecretInput(label, state, enabled) }
}

@Composable
internal fun SecretInput(label: String, state: TextFieldState, enabled: Boolean, modifier: Modifier = Modifier) {
    BasicSecureTextField(
        state = state,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().semantics { contentDescription = label },
        textStyle = MiuixTheme.textStyles.main.copy(color = MiuixTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
        decorator = { field ->
            Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                Hint(label)
                Spacer(Modifier.height(5.dp))
                field()
            }
        },
    )
}

@Composable
internal fun Hint(text: String) {
    Text(text, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
}

@Composable
internal fun ErrorText(message: StringResource?) {
    if (message == null) return
    val text = when (message) {
        Res.string.vault_count_limit, Res.string.transfer_backup_count_limit, Res.string.account_file_count ->
            stringResource(message, AccountCodec.MAX_COUNT)
        else -> stringResource(message)
    }
    Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MiuixTheme.textStyles.subtitle, color = MiuixTheme.colorScheme.error)
}

@Composable
internal fun Primary(label: String, busy: Boolean, action: () -> Unit) {
    TextButton(if (busy) stringResource(Res.string.working) else label, action, Modifier.fillMaxWidth(), enabled = !busy,
        colors = ButtonDefaults.textButtonColorsPrimary())
}

internal fun passwordError(password: String, confirmation: String): StringResource? = when {
    password.isBlank() || password.length < 8 -> Res.string.password_short
    password != confirmation -> Res.string.password_mismatch
    else -> null
}
