package top.yukonga.authix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.resources.Res
import top.yukonga.authix.resources.back
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

@Composable
internal fun BarAction(symbol: VariableSymbol, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    GlassIconButton(onClick, modifier) {
        Symbol(symbol, label, Modifier.size(24.dp), tint = MiuixTheme.colorScheme.onSurface)
    }
}

@Composable
internal fun safeInsets() = WindowInsets.systemBars.union(WindowInsets.displayCutout).union(WindowInsets.captionBar)

// Keep the spring outside the bar connection: only real scrolling may collapse the title.
@Composable
internal fun Modifier.pageScroll(behavior: ScrollBehavior): Modifier {
    val state = behavior.state
    val updateOffset: (Float) -> Unit = remember(state) { { state.overscrollOffset = it } }
    return overScrollVertical(onOffsetChanged = updateOffset).nestedScroll(behavior.nestedScrollConnection)
}

@Composable
internal fun GlassPage(
    title: String,
    scrolled: Boolean,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    backLabel: String = stringResource(Res.string.back),
    barModifier: Modifier = Modifier,
    scroll: ScrollBehavior? = null,
    actions: @Composable RowScope.() -> Unit = {},
    tabs: @Composable (LayerBackdrop?) -> Unit = {},
    floating: @Composable (LayerBackdrop?) -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val safe = safeInsets()
    val horizontal = safe.only(WindowInsetsSides.Horizontal)
    val direction = LocalLayoutDirection.current
    val window = LocalWindowInfo.current.containerDpSize
    val margins = horizontal.asPaddingValues()
    val usableWidth = window.width - margins.calculateLeftPadding(direction) - margins.calculateRightPadding(direction)
    val wide = usableWidth >= 600.dp && (window.width >= 840.dp || window.height < window.width * 1.2f)
    val surface = MiuixTheme.colorScheme.surface
    // The bar and FAB sample just the body. The root scene separately includes these controls.
    val body = if (LocalPageBackdrop.current != null) rememberLayerBackdrop(backgroundColor = surface) else null
    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        contentWindowInsets = safe.only(WindowInsetsSides.Vertical),
        topBar = {
            GlassTopAppBar(
                title = title,
                modifier = barModifier,
                expandable = !wide,
                scrollBehavior = scroll,
                isContentScrolled = scrolled,
                backdrop = body,
                progressiveBlur = body != null,
                defaultWindowInsetsPadding = false,
                contentModifier = Modifier.windowInsetsPadding(horizontal).windowInsetsPadding(safe.only(WindowInsetsSides.Top)),
                navigationIcon = {
                    if (onBack != null) {
                        GlassIconButton(onClick = onBack) {
                            Symbol(
                                MiuixIcons.Symbol.ChevronBackward, backLabel,
                                Modifier.size(28.dp).graphicsLayer { scaleX = if (direction == LayoutDirection.Rtl) -1f else 1f },
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    }
                },
                actions = actions,
                bottomContent = { tabs(body) },
            )
        },
        floatingActionButton = { floating(body) },
    ) { padding ->
        val background = if (body == null) Modifier.background(surface) else Modifier.layerBackdrop(body)
        Box(Modifier.fillMaxSize().then(background).windowInsetsPadding(horizontal), Alignment.TopCenter) {
            content(padding)
        }
    }
}
