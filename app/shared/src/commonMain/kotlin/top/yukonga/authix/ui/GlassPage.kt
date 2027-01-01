package top.yukonga.authix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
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
import top.yukonga.miuix.kmp.glass.GlassNavigationRailDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

@Composable
internal fun BarAction(symbol: VariableSymbol, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    GlassIconButton(onClick, modifier) {
        Symbol(symbol, label, Modifier.size(28.dp), tint = MiuixTheme.colorScheme.onSurface)
    }
}

internal data class AdaptiveLayout(val wide: Boolean, val expandRail: Boolean)

internal val LocalAdaptiveLayout = staticCompositionLocalOf<AdaptiveLayout?> { null }

@Composable
internal fun GlassBackButton(label: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val direction = LocalLayoutDirection.current
    GlassIconButton(onClick = onBack, modifier = modifier) {
        Symbol(
            MiuixIcons.Symbol.ChevronBackward,
            label,
            Modifier.size(28.dp).graphicsLayer { scaleX = if (direction == LayoutDirection.Rtl) -1f else 1f },
            tint = MiuixTheme.colorScheme.onSurface,
        )
    }
}

@Composable
internal fun safeInsets() = WindowInsets.systemBars.union(WindowInsets.displayCutout).union(WindowInsets.captionBar)

internal fun useNavigationRail(width: Dp, height: Dp, usableWidth: Dp) = usableWidth >= 600.dp && (width >= 840.dp || height < width * 1.2f)

internal fun adaptiveLayout(width: Dp, height: Dp, usableWidth: Dp) = AdaptiveLayout(
    wide = useNavigationRail(width, height, usableWidth),
    expandRail = width >= 1200.dp,
)

@Composable
internal fun isWideLayout(): Boolean {
    LocalAdaptiveLayout.current?.let { return it.wide }
    val direction = LocalLayoutDirection.current
    val window = LocalWindowInfo.current.containerDpSize
    val margins = safeInsets().asPaddingValues()
    return useNavigationRail(
        window.width,
        window.height,
        window.width - margins.calculateLeftPadding(direction) - margins.calculateRightPadding(direction),
    )
}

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
    barModifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    backLabel: String = stringResource(Res.string.back),
    scroll: ScrollBehavior? = null,
    actions: @Composable RowScope.() -> Unit = {},
    tabs: @Composable (LayerBackdrop?) -> Unit = {},
    floating: @Composable (LayerBackdrop?) -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val safe = safeInsets()
    val aligned = remember(safe) { safe.union(WindowInsets(top = GlassNavigationRailDefaults.MinTopInset)) }
    val home = LocalHomeInsets.current
    val rail = home?.rail
    val horizontal = (if (rail == null) safe else safe.add(home)).only(WindowInsetsSides.Horizontal)
    val wide = if (home == null) isWideLayout() else rail != null
    val surface = MiuixTheme.colorScheme.surface
    // The bar and FAB sample just the body. The root scene separately includes these controls.
    val body = if (LocalPageBackdrop.current != null) rememberLayerBackdrop(backgroundColor = surface) else null
    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        contentWindowInsets = (if (home == null) safe else safe.union(home)).only(WindowInsetsSides.Vertical),
        topBar = {
            GlassTopAppBar(
                title = title,
                expandable = !wide,
                titleAlpha = { rail?.progress ?: 1f },
                centerObstructionStart = if (rail != null && !rail.expanded && rail.collapsedWidth > 0.dp) rail.collapsedStart else Dp.Unspecified,
                scrollBehavior = scroll,
                isContentScrolled = scrolled,
                backdrop = body,
                progressiveBlur = body != null,
                defaultWindowInsetsPadding = false,
                contentModifier = barModifier
                    .windowInsetsPadding(horizontal)
                    .windowInsetsPadding(aligned.only(WindowInsetsSides.Top))
                    .consumeWindowInsets(WindowInsets.systemBars.only(WindowInsetsSides.Top)),
                navigationIcon = {
                    if (onBack != null) GlassBackButton(backLabel, onBack)
                },
                actions = { Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions) },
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
