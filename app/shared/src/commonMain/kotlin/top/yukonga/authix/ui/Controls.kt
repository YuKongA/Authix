package top.yukonga.authix.ui

import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.resources.Res
import top.yukonga.authix.resources.mark_foreground
import top.yukonga.authix.resources.password_mismatch
import top.yukonga.authix.resources.password_placeholder
import top.yukonga.authix.resources.password_short
import top.yukonga.authix.resources.working
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.max

private val AuthixMarkGradient = Brush.verticalGradient(
    listOf(Color(0xFF101010), Color(0xFF323232)),
)

@Composable
fun AuthixMark(
    modifier: Modifier = Modifier,
    size: Dp = 88.dp,
    cornerRadius: Dp = size * (24f / 88f),
    contentDescription: String? = null,
) {
    Box(
        modifier = modifier
            .size(size)
            .squircleClip(cornerRadius)
            .background(AuthixMarkGradient),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(Res.drawable.mark_foreground),
            contentDescription = contentDescription,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
internal fun SmoothSpacedColumn(
    spacing: Dp,
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val spacingPx = spacing.roundToPx()
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(childConstraints) }
        var width = constraints.minWidth
        val positions = IntArray(placeables.size)
        var y = 0
        var prevVisible = 0
        for (index in placeables.indices) {
            val placeable = placeables[index]
            if (placeable.width > width) width = placeable.width
            // Ramp each gap proportionally while a child expands from or shrinks to 0px.
            y += minOf(prevVisible, placeable.height)
            positions[index] = y
            y += placeable.height
            if (placeable.height > prevVisible) {
                prevVisible = minOf(placeable.height, spacingPx)
            }
        }
        val finalWidth = width.coerceIn(constraints.minWidth, constraints.maxWidth)
        val finalHeight = y.coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(finalWidth, finalHeight) {
            for (index in placeables.indices) {
                val placeable = placeables[index]
                val x = horizontalAlignment.align(placeable.width, finalWidth, layoutDirection)
                placeable.placeRelative(x, positions[index])
            }
        }
    }
}

@Composable
internal fun Form(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    maxWidth: Dp = 640.dp,
    contentPadding: PaddingValues = PaddingValues(12.dp),
    content: @Composable () -> Unit,
) {
    val scroll = rememberScrollState()
    val bar = MiuixScrollBehavior()
    GlassPage(title, scroll.canScrollBackward, modifier = modifier, onBack = onBack, scroll = bar) { insets ->
        SmoothSpacedColumn(
            spacing = 12.dp,
            modifier = Modifier.widthIn(max = maxWidth).fillMaxSize().consumeWindowInsets(insets)
                .imePadding().pageScroll(bar).verticalScroll(scroll, overscrollEffect = null)
                .padding(insets).padding(contentPadding),
            content = content,
        )
    }
}

@Composable
internal fun PreferenceGroup(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    // The parent supplies the outer 12 dp. Keep the title and its card in one spacing slot.
    Column(modifier) {
        SmallTitle(title, insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp))
        Card(content = content)
    }
}

@Composable
internal fun EditRow(
    title: String,
    state: TextFieldState,
    enabled: Boolean,
    inputModifier: Modifier = Modifier,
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
    val currentOnClearError by rememberUpdatedState(onClearError)
    val hasError = error != null
    if (hasError) {
        LaunchedEffect(error) { notice.bringIntoView() }
        LaunchedEffect(error) {
            snapshotFlow { state.text }.drop(1).first()
            currentOnClearError()
        }
    }
    val titleColor = if (enabled) colors.onSurface else colors.disabledOnSecondaryVariant
    val targetValueColor = when {
        hasError -> colors.error
        enabled -> colors.onSurface
        else -> colors.disabledOnSecondaryVariant
    }
    val valueColor by animateColorAsState(
        targetValue = targetValueColor,
        animationSpec = tween(durationMillis = 180, easing = NoticeEaseOut),
        label = "editRowValueColor",
    )
    val placeholderColor = if (enabled) colors.onSurfaceVariantActions else colors.disabledOnSecondaryVariant
    val textStyle = MiuixTheme.textStyles.main.copy(textAlign = TextAlign.End, color = valueColor)
    val keyboardOptions = KeyboardOptions(
        autoCorrectEnabled = false,
        keyboardType = when {
            numeric -> KeyboardType.Number
            secret -> KeyboardType.Password
            else -> KeyboardType.Text
        },
        imeAction = imeAction,
    )
    val fieldModifier = inputModifier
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
                                    Text(
                                        hint,
                                        color = placeholderColor,
                                        style = MiuixTheme.textStyles.main,
                                        textAlign = TextAlign.End,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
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
                                    Text(
                                        hint,
                                        color = placeholderColor,
                                        style = MiuixTheme.textStyles.main,
                                        textAlign = TextAlign.End,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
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
        InlineError(error, Modifier.padding(top = 6.dp))
        CapturedAnimatedVisibility(
            visible = error == null && summary != null,
            enter = InlineNoticeEnterTransition,
            exit = InlineNoticeExitTransition,
            label = "EditRowSummary",
        ) {
            if (summary != null) {
                Text(
                    text = summary,
                    modifier = Modifier.padding(top = 4.dp),
                    style = MiuixTheme.textStyles.body2,
                    color = if (enabled) colors.onSurfaceVariantSummary else colors.disabledOnSecondaryVariant,
                )
            }
        }
    }
}

@Composable
internal fun SecretField(
    label: String,
    state: TextFieldState,
    enabled: Boolean = true,
    imeAction: ImeAction = ImeAction.Done,
) {
    Card(Modifier.fillMaxWidth()) { SecretInput(label, state, enabled, imeAction = imeAction) }
}

@Composable
internal fun SecretCardGroup(content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), content = content)
}

@Composable
internal fun SecretInput(
    label: String,
    state: TextFieldState,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Next,
) {
    EditRow(
        title = label,
        state = state,
        enabled = enabled,
        hint = stringResource(Res.string.password_placeholder),
        secret = true,
        imeAction = imeAction,
        inputModifier = modifier,
    )
}

@Composable
internal fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
}

@Composable
internal fun Primary(label: String, busy: Boolean, action: () -> Unit) {
    TextButton(
        if (busy) stringResource(Res.string.working) else label,
        action,
        Modifier.fillMaxWidth(),
        enabled = !busy,
        colors = ButtonDefaults.textButtonColorsPrimary(),
    )
}

internal fun passwordError(password: String, confirmation: String): StringResource? = when {
    password.isBlank() || password.length < 8 -> Res.string.password_short
    password != confirmation -> Res.string.password_mismatch
    else -> null
}
