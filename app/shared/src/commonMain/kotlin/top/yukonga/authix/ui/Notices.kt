package top.yukonga.authix.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.accounts.AccountCodec
import top.yukonga.authix.resources.Res
import top.yukonga.authix.resources.account_file_count
import top.yukonga.authix.resources.dismiss
import top.yukonga.authix.resources.transfer_backup_count_limit
import top.yukonga.authix.resources.vault_count_limit
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class NoticeTone { INFO, WARNING, ERROR, SUCCESS, NEUTRAL }

internal val NoticeEaseOut = CubicBezierEasing(0.2f, 0f, 0f, 1f)

internal val NoticeSizeSpec = spring<IntSize>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow,
)

private val NoticeColorSpec = tween<Color>(durationMillis = 220, easing = NoticeEaseOut)
private val NoticeScaleOrigin = TransformOrigin(0.5f, 0.25f)

internal val NoticeEnterTransition: EnterTransition =
    fadeIn(tween(durationMillis = 220, easing = NoticeEaseOut)) +
        expandVertically(
            animationSpec = NoticeSizeSpec,
            expandFrom = Alignment.Top,
        ) +
        scaleIn(
            initialScale = 0.96f,
            transformOrigin = NoticeScaleOrigin,
            animationSpec = tween(durationMillis = 260, easing = NoticeEaseOut),
        )

internal val NoticeExitTransition: ExitTransition =
    fadeOut(tween(durationMillis = 140, easing = NoticeEaseOut)) +
        shrinkVertically(
            animationSpec = tween(durationMillis = 180, easing = NoticeEaseOut),
            shrinkTowards = Alignment.Top,
        ) +
        scaleOut(
            targetScale = 0.96f,
            transformOrigin = NoticeScaleOrigin,
            animationSpec = tween(durationMillis = 160, easing = NoticeEaseOut),
        )

internal val InlineNoticeEnterTransition: EnterTransition =
    fadeIn(tween(durationMillis = 180, easing = NoticeEaseOut)) +
        expandVertically(
            animationSpec = tween(durationMillis = 220, easing = NoticeEaseOut),
            expandFrom = Alignment.Top,
        )

internal val InlineNoticeExitTransition: ExitTransition =
    fadeOut(tween(durationMillis = 120, easing = NoticeEaseOut)) +
        shrinkVertically(
            animationSpec = tween(durationMillis = 160, easing = NoticeEaseOut),
            shrinkTowards = Alignment.Top,
        )

@Composable
internal fun rememberGateControlsEnterTransition(): EnterTransition {
    val offsetPx = with(LocalDensity.current) { 16.dp.roundToPx() }
    return remember(offsetPx) {
        fadeIn(tween(durationMillis = 220, easing = NoticeEaseOut)) +
            slideInVertically(
                animationSpec = spring<IntOffset>(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                initialOffsetY = { -offsetPx },
            ) +
            scaleIn(
                animationSpec = tween(durationMillis = 260, easing = NoticeEaseOut),
                initialScale = 0.97f,
                transformOrigin = TransformOrigin(0.5f, 0f),
            )
    }
}

@Composable
internal fun rememberGateControlsExitTransition(): ExitTransition {
    val offsetPx = with(LocalDensity.current) { 10.dp.roundToPx() }
    return remember(offsetPx) {
        fadeOut(tween(durationMillis = 140, easing = NoticeEaseOut)) +
            slideOutVertically(
                animationSpec = tween(durationMillis = 160, easing = NoticeEaseOut),
                targetOffsetY = { -offsetPx },
            ) +
            scaleOut(
                animationSpec = tween(durationMillis = 150, easing = NoticeEaseOut),
                targetScale = 0.97f,
                transformOrigin = TransformOrigin(0.5f, 0f),
            )
    }
}

internal fun noticeSwapTransition(): ContentTransform = ContentTransform(
    targetContentEnter = fadeIn(tween(durationMillis = 200, delayMillis = 40, easing = NoticeEaseOut)) +
        scaleIn(
            animationSpec = tween(durationMillis = 240, easing = NoticeEaseOut),
            initialScale = 0.97f,
            transformOrigin = NoticeScaleOrigin,
        ),
    initialContentExit = fadeOut(tween(durationMillis = 120, easing = NoticeEaseOut)) +
        scaleOut(
            animationSpec = tween(durationMillis = 140, easing = NoticeEaseOut),
            targetScale = 0.97f,
            transformOrigin = NoticeScaleOrigin,
        ),
    sizeTransform = SizeTransform(clip = true) { _, _ -> NoticeSizeSpec },
)

internal fun noticeEnterFromEmptyTransition(): ContentTransform = ContentTransform(
    targetContentEnter = fadeIn(tween(durationMillis = 220, easing = NoticeEaseOut)) +
        scaleIn(
            animationSpec = tween(durationMillis = 260, easing = NoticeEaseOut),
            initialScale = 0.96f,
            transformOrigin = NoticeScaleOrigin,
        ),
    initialContentExit = ExitTransition.None,
    sizeTransform = SizeTransform(clip = true) { _, _ -> NoticeSizeSpec },
)

internal fun noticeExitToEmptyTransition(): ContentTransform = ContentTransform(
    targetContentEnter = EnterTransition.None,
    initialContentExit = fadeOut(tween(durationMillis = 140, easing = NoticeEaseOut)) +
        scaleOut(
            animationSpec = tween(durationMillis = 160, easing = NoticeEaseOut),
            targetScale = 0.96f,
            transformOrigin = NoticeScaleOrigin,
        ),
    sizeTransform = SizeTransform(clip = true) { _, _ -> tween(durationMillis = 180, easing = NoticeEaseOut) },
)

private fun noticeCopyTransition(): ContentTransform = ContentTransform(
    targetContentEnter = fadeIn(tween(durationMillis = 180, delayMillis = 40, easing = NoticeEaseOut)),
    initialContentExit = fadeOut(tween(durationMillis = 120, easing = NoticeEaseOut)),
    sizeTransform = SizeTransform(clip = true) { _, _ -> NoticeSizeSpec },
)

@Composable
internal fun AnimatedNoticeVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    label: String = "NoticeVisibility",
    content: @Composable () -> Unit,
) {
    CapturedAnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = NoticeEnterTransition,
        exit = NoticeExitTransition,
        label = label,
        content = content,
    )
}

private data class NoticeCopy(
    val title: String?,
    val body: String?,
    val detail: String?,
)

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
    val containerColor by animateColorAsState(palette.container, NoticeColorSpec, label = "noticeContainer")
    val titleColor by animateColorAsState(palette.title, NoticeColorSpec, label = "noticeTitle")
    val bodyColor by animateColorAsState(palette.body, NoticeColorSpec, label = "noticeBody")
    val detailColor by animateColorAsState(palette.detail, NoticeColorSpec, label = "noticeDetail")
    val cardModifier = modifier.fillMaxWidth().then(
        if (live) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
    )
    Card(
        modifier = cardModifier,
        colors = CardDefaults.defaultColors(color = containerColor),
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (title != null || body != null || detail != null) {
                    AnimatedContent(
                        targetState = NoticeCopy(title, body, detail),
                        transitionSpec = { noticeCopyTransition() },
                        label = "NoticeCardCopy",
                    ) { copy ->
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (copy.title != null) {
                                Text(
                                    copy.title,
                                    style = MiuixTheme.textStyles.body1,
                                    fontWeight = FontWeight.SemiBold,
                                    color = titleColor,
                                )
                            }
                            if (copy.body != null) {
                                Text(
                                    copy.body,
                                    style = MiuixTheme.textStyles.body2,
                                    color = if (copy.title == null) titleColor else bodyColor,
                                )
                            }
                            if (copy.detail != null) {
                                Text(
                                    copy.detail,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = detailColor,
                                )
                            }
                        }
                    }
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
                        MiuixIcons.Symbol.Close,
                        stringResource(Res.string.dismiss),
                        Modifier.size(18.dp),
                        tint = detailColor,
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
    AnimatedNoticeVisibility(visible = message != null, label = "ErrorBanner") {
        if (message != null) {
            NoticeCard(
                tone = NoticeTone.ERROR,
                modifier = modifier,
                body = errorMessage(message),
                live = true,
                onDismiss = onDismiss,
            )
        }
    }
}

@Composable
internal fun InlineError(message: StringResource?, modifier: Modifier = Modifier) {
    CapturedAnimatedVisibility(
        visible = message != null,
        enter = InlineNoticeEnterTransition,
        exit = InlineNoticeExitTransition,
        label = "InlineError",
    ) {
        if (message != null) {
            AnimatedContent(
                targetState = message,
                modifier = modifier,
                transitionSpec = { noticeCopyTransition() },
                label = "InlineErrorText",
            ) { target ->
                Text(
                    errorMessage(target),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.error,
                )
            }
        }
    }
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
    val targetTextColor = when (tone) {
        NoticeTone.NEUTRAL -> palette.detail
        NoticeTone.WARNING -> palette.title
        else -> palette.accent
    }
    val containerColor by animateColorAsState(palette.container, NoticeColorSpec, label = "statusTagContainer")
    val textColor by animateColorAsState(targetTextColor, NoticeColorSpec, label = "statusTagText")
    Box(
        modifier
            .squircleSurface(containerColor, 8.dp)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        AnimatedContent(
            targetState = text,
            transitionSpec = { noticeCopyTransition() },
            label = "StatusTagText",
        ) { label ->
            Text(
                label,
                style = MiuixTheme.textStyles.footnote2,
                fontWeight = FontWeight.Medium,
                color = textColor,
            )
        }
    }
}
