package top.yukonga.authix.ui

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.resources.*
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.ui.security.SettingsScreen
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AppSettings
import top.yukonga.miuix.kmp.icon.symbol.PrivacySecurity
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.utils.PagerGestureNestedScrollConnection
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec
import top.yukonga.miuix.kmp.utils.pagerGestureOverride
import top.yukonga.miuix.kmp.utils.springAnimateToPage

internal val LocalHomeInsets = staticCompositionLocalOf<HomeInsets?> { null }

// Both page scaffolds draw edge to edge. Resolve the floating rail's animated width at layout time.
internal class HomeInsets(val rail: GlassNavigationRailState?, private val padding: PaddingValues) : WindowInsets {
    private fun start(density: Density) = with(density) {
        if (rail == null) 0 else ((GlassNavigationRailDefaults.ExpandedWidth + GlassNavigationRailDefaults.Margin) * rail.progress).roundToPx()
    }

    override fun getLeft(density: Density, layoutDirection: LayoutDirection) = if (layoutDirection == LayoutDirection.Ltr) start(density) else 0
    override fun getRight(density: Density, layoutDirection: LayoutDirection) = if (layoutDirection == LayoutDirection.Rtl) start(density) else 0
    override fun getTop(density: Density) = 0
    override fun getBottom(density: Density) = with(density) { padding.calculateBottomPadding().roundToPx() }
}

@Composable
internal fun HomePager(state: AuthixState, device: DeviceUnlock, transfers: TransferHost) {
    val accounts = stringResource(Res.string.account_title)
    val settings = stringResource(Res.string.settings)
    val items = remember(accounts, settings) {
        listOf(
            GlassNavigationItem(MiuixIcons.Symbol.PrivacySecurity.toImageVector(), accounts),
            GlassNavigationItem(MiuixIcons.Symbol.AppSettings.toImageVector(), settings),
        )
    }
    // Only the unlocked session owns the selected tab, not a saved activity or a detail entry.
    val pager = remember { PagerState(currentPage = state.tab.ordinal) { HomeTab.entries.size } }
    val fling = PagerDefaults.flingBehavior(state = pager, snapAnimationSpec = PagerNavigationSpringSpec)
    val current = state.page == Page.HOME
    val interactive = state.display == AppDisplay.FOREGROUND
    val add = remember(interactive) { ModalFocus() }
    val search = remember(interactive) { ModalFocus() }
    val canPage = current && interactive && !state.busy && !add.active && !search.active
    val crossAxis = state.crossAxisInterception
    val scope = rememberCoroutineScope()
    val select: (Int) -> Unit = { index ->
        if (canPage && index != pager.targetPage) scope.launch { pager.springAnimateToPage(index) }
    }
    LaunchedEffect(current, canPage, crossAxis) {
        if (!current) return@LaunchedEffect
        // Detaching a gesture handler can cancel a snap without changing the page index.
        // Restore the session's last committed tab before accepting more page changes.
        val target = state.tab.ordinal
        if (pager.currentPage != target || pager.currentPageOffsetFraction != 0f || pager.isScrollInProgress) {
            pager.requestScrollToPage(target)
        }
        if (canPage) snapshotFlow { pager.settledPage }.collect { state.selectTab(HomeTab.entries[it]) }
    }
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = current && interactive && (state.onSettings || pager.isScrollInProgress),
        onBackCompleted = { select(HomeTab.ACCOUNTS.ordinal) },
    )

    val safe = safeInsets()
    val wide = isWideLayout()
    val rail = if (wide) rememberGlassNavigationRailState(initialExpanded = true) else null
    val backdrop = if (LocalPageBackdrop.current != null) rememberLayerBackdrop() else null
    val selected = pager.currentPage
    val navigation = if (add.active) coveredPage else Modifier
    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (!wide && !search.active) {
                val insets = safe.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom).union(WindowInsets(bottom = 24.dp))
                Box(Modifier.fillMaxWidth().windowInsetsPadding(insets).padding(horizontal = 24.dp), Alignment.BottomCenter) {
                    GlassNavigationBar(
                        items = items, selectedIndex = selected, onSelect = select, backdrop = backdrop,
                        modifier = navigation.widthIn(max = 300.dp), defaultWindowInsetsPadding = false,
                        trailingAction = if (selected == HomeTab.ACCOUNTS.ordinal) {
                            { AddAccountButton(add, backdrop) { if (canPage && !pager.isScrollInProgress) add.open() } }
                        } else null,
                    )
                }
            }
        },
    ) { padding ->
        val insets = remember(rail, padding) { HomeInsets(rail, padding) }
        CompositionLocalProvider(LocalHomeInsets provides insets) {
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize()
                    .pagerGestureOverride(pager, fling, enabled = canPage && crossAxis)
                    .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier),
                userScrollEnabled = canPage && !crossAxis,
                pageNestedScrollConnection = if (crossAxis) PagerGestureNestedScrollConnection
                    else PagerDefaults.pageNestedScrollConnection(pager, Orientation.Horizontal),
                flingBehavior = fling,
                beyondViewportPageCount = 1,
                overscrollEffect = null,
            ) { index ->
                val tab = HomeTab.entries[index]
                val active = tab == state.tab && !pager.isScrollInProgress
                Box(Modifier.fillMaxSize().then(if (active) Modifier else coveredPage)) {
                    when (tab) {
                        HomeTab.ACCOUNTS -> AccountsScreen(state, transfers, add, search)
                        HomeTab.SETTINGS -> SettingsScreen(state, device, transfers)
                    }
                }
            }
        }
        if (rail != null && !search.active) {
            GlassNavigationRail(
                items = items, selectedIndex = selected, onSelect = select, backdrop = backdrop, state = rail,
                modifier = navigation.windowInsetsPadding(safe), defaultWindowInsetsPadding = false,
                expandContentDescription = stringResource(Res.string.expand_rail),
                collapseContentDescription = stringResource(Res.string.collapse_rail),
            )
        }
    }
}
