package top.yukonga.authix.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.accounts.AccountCodec
import top.yukonga.authix.resources.*
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close2
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class NoticeTone { INFO, WARNING, ERROR, SUCCESS, NEUTRAL }

private class NoticePalette(
    val container: Color,
    val accent: Color,
    val title: Color,
    val body: Color,
    val detail: Color,
)

@Composable
private fun NoticeTone.palette(): NoticePalette {
    val colors = MiuixTheme.colorScheme
    val dark = colors.surface.luminance() < 0.5f
    return when (this) {
        NoticeTone.INFO -> NoticePalette(
            container = colors.tertiaryContainer,
            accent = colors.onTertiaryContainer,
            title = colors.onSurface,
            body = colors.onSurfaceSecondary,
            detail = colors.onSurfaceVariantSummary,
        )
        NoticeTone.WARNING -> NoticePalette(
            container = if (dark) Color(0xFF332614) else Color(0xFFFFF4E5),
            accent = if (dark) Color(0xFFFFB74D) else Color(0xFFD97706),
            title = if (dark) Color(0xFFFFE0B2) else Color(0xFF6B3400),
            body = if (dark) Color(0xD9FFE0B2) else Color(0xCC5C3409),
            detail = if (dark) Color(0xB3FFE0B2) else Color(0xA65C3409),
        )
        NoticeTone.ERROR -> NoticePalette(
            container = lerp(colors.surfaceContainer, colors.error, if (dark) 0.18f else 0.08f),
            accent = colors.error,
            title = colors.onErrorContainer,
            body = colors.onErrorContainer,
            detail = colors.onErrorContainer.copy(alpha = 0.8f),
        )
        NoticeTone.SUCCESS -> NoticePalette(
            container = if (dark) Color(0xFF152E1E) else Color(0xFFECF9F0),
            accent = if (dark) Color(0xFF5AD08A) else Color(0xFF1B874B),
            title = if (dark) Color(0xFFD2F5DF) else Color(0xFF124D2B),
            body = if (dark) Color(0xD9D2F5DF) else Color(0xCC1B4D31),
            detail = if (dark) Color(0xB3D2F5DF) else Color(0xA61B4D31),
        )
        NoticeTone.NEUTRAL -> NoticePalette(
            container = colors.surfaceContainerHigh,
            accent = colors.onSurfaceVariantSummary,
            title = colors.onSurface,
            body = colors.onSurfaceSecondary,
            detail = colors.onSurfaceVariantSummary,
        )
    }
}

@Composable
internal fun errorMessage(message: StringResource): String = when (message) {
    Res.string.vault_count_limit, Res.string.transfer_backup_count_limit, Res.string.account_file_count ->
        stringResource(message, AccountCodec.MAX_COUNT)
    else -> stringResource(message)
}

@Composable
internal fun NoticeCard(
    tone: NoticeTone,
    modifier: Modifier = Modifier,
    title: String? = null,
    body: String? = null,
    detail: String? = null,
    live: Boolean = tone == NoticeTone.ERROR,
    onDismiss: (() -> Unit)? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val palette = tone.palette()
    val cardModifier = modifier.fillMaxWidth().then(
        if (live) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
    )
    Card(
        modifier = cardModifier,
        colors = CardDefaults.defaultColors(color = palette.container),
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (title != null) {
                    Text(
                        title,
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.title,
                    )
                }
                if (body != null) {
                    Text(
                        body,
                        style = MiuixTheme.textStyles.body2,
                        color = if (title == null) palette.title else palette.body,
                    )
                }
                if (detail != null) {
                    Text(
                        detail,
                        style = MiuixTheme.textStyles.footnote1,
                        color = palette.detail,
                    )
                }
                if (content != null) {
                    Spacer(Modifier.height(4.dp))
                    content()
                }
            }
            if (onDismiss != null) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(32.dp),
                ) {
                    Symbol(
                        MiuixIcons.Symbol.Close2,
                        stringResource(Res.string.dismiss),
                        Modifier.size(18.dp),
                        tint = palette.detail,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ErrorBanner(
    message: StringResource?,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null,
) {
    if (message == null) return
    NoticeCard(
        tone = NoticeTone.ERROR,
        modifier = modifier,
        body = errorMessage(message),
        live = true,
        onDismiss = onDismiss,
    )
}

@Composable
internal fun InlineError(message: StringResource?, modifier: Modifier = Modifier) {
    if (message == null) return
    Text(
        errorMessage(message),
        modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MiuixTheme.textStyles.footnote1,
        color = MiuixTheme.colorScheme.error,
    )
}

@Composable
internal fun StatusCard(
    tone: NoticeTone,
    body: String,
    modifier: Modifier = Modifier,
    title: String? = null,
) {
    val palette = tone.palette()
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(color = palette.container),
        insideMargin = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
    ) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (title != null) {
                Text(
                    title,
                    style = MiuixTheme.textStyles.title4,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.title,
                    textAlign = TextAlign.Center,
                )
            }
            Text(
                body,
                style = MiuixTheme.textStyles.body2,
                color = palette.body,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun StatusTag(text: String, tone: NoticeTone, modifier: Modifier = Modifier) {
    val palette = tone.palette()
    val textColor = when (tone) {
        NoticeTone.NEUTRAL -> palette.detail
        NoticeTone.WARNING -> palette.title
        else -> palette.accent
    }
    Box(
        modifier
            .squircleSurface(palette.container, 8.dp)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text,
            style = MiuixTheme.textStyles.footnote2,
            fontWeight = FontWeight.Medium,
            color = textColor,
        )
    }
}
