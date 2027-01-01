package top.yukonga.authix.ui

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.resources.Res
import top.yukonga.authix.resources.account_title
import top.yukonga.authix.resources.collapse_rail
import top.yukonga.authix.resources.expand_rail
import top.yukonga.authix.resources.settings
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.ui.security.SettingsScreen
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassNavigationRail
import top.yukonga.miuix.kmp.glass.GlassNavigationRailDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationRailState
import top.yukonga.miuix.kmp.glass.rememberGlassNavigationRailState
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.PrivacySecurity
import top.yukonga.miuix.kmp.icon.symbol.SettingsFill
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

    val searchTop: () -> Dp = {
        if (rail == null) {
            0.dp
        } else {
            (GlassNavigationRailDefaults.CollapsedTop + GlassNavigationRailDefaults.CollapsedHeight + 4.dp) * (1f - rail.progress)
        }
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
            GlassNavigationItem(MiuixIcons.Symbol.SettingsFill.toImageVector(), settings),
        )
    }
    // Only the unlocked session owns the selected tab, not a saved activity or a detail entry.
    val pager = remember { PagerState(currentPage = state.tab.ordinal) { HomeTab.entries.size } }
    val fling = PagerDefaults.flingBehavior(state = pager, snapAnimationSpec = PagerNavigationSpringSpec)
    val current = state.page == Page.HOME
    val interactive = state.display == AppDisplay.FOREGROUND
    val add = remember(interactive) { ModalFocus() }
    val search = remember(interactive) { ModalFocus() }
    val canPage = current && interactive && !state.busy && !add.active
    val canSwipe = canPage && !search.active
    val crossAxis = state.crossAxisInterception
    val scope = rememberCoroutineScope()
    var selected by remember { mutableIntStateOf(state.tab.ordinal) }
    var navigating by remember { mutableStateOf(false) }
    var navJob by remember { mutableStateOf<Job?>(null) }
    val select: (Int) -> Unit = { index ->
        if (canPage) {
            if (search.visible) search.dismiss()
            if (index != selected || index != pager.targetPage) {
                navJob?.cancel()
                selected = index
                navigating = true
                navJob = scope.launch {
                    val myJob = coroutineContext.job
                    try {
                        pager.springAnimateToPage(index)
                    } finally {
                        if (navJob == myJob) {
                            navigating = false
                            if (pager.currentPage != index) {
                                selected = pager.currentPage
                            }
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.collect { page ->
            if (!navigating && selected != page) selected = page
        }
    }
    LaunchedEffect(current, canPage, crossAxis) {
        if (!current) return@LaunchedEffect
        // Detaching a gesture handler can cancel a snap without changing the page index.
        // Restore the session's last committed tab before accepting more page changes.
        val target = state.tab.ordinal
        if (pager.currentPage != target || pager.currentPageOffsetFraction != 0f || pager.isScrollInProgress) {
            navJob?.cancel()
            navigating = false
            pager.requestScrollToPage(target)
            selected = target
        }
        if (canPage) snapshotFlow { pager.settledPage }.collect { state.selectTab(HomeTab.entries[it]) }
    }
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = current && interactive && (state.onSettings || pager.isScrollInProgress),
        onBackCompleted = { select(HomeTab.ACCOUNTS.ordinal) },
    )

    val safe = safeInsets()
    val aligned = remember(safe) { safe.union(WindowInsets(top = GlassNavigationRailDefaults.MinTopInset)) }
    val adaptive = LocalAdaptiveLayout.current ?: AdaptiveLayout(isWideLayout(), expandRail = false)
    val wide = adaptive.wide
    val railState = rememberGlassNavigationRailState(initialExpanded = adaptive.expandRail)
    // Only crossing the breakpoint overrides a restored manual choice.
    var previousExpandRail by rememberSaveable { mutableStateOf(adaptive.expandRail) }
    LaunchedEffect(adaptive.expandRail) {
        if (previousExpandRail != adaptive.expandRail) {
            railState.expanded = adaptive.expandRail
            previousExpandRail = adaptive.expandRail
        }
    }
    val rail = if (wide) railState else null
    val backdrop = if (LocalPageBackdrop.current != null) rememberLayerBackdrop() else null
    val navigation = if (add.active) coveredPage else Modifier
    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (!wide) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp), Alignment.BottomCenter) {
                    GlassNavigationBar(
                        items = items,
                        selectedIndex = selected,
                        onSelect = select,
                        backdrop = backdrop,
                        modifier = navigation.widthIn(max = 300.dp),
                        capsuleMaxWidth = GlassNavigationBarDefaults.maxWidth(items.size),
                        trailingAction = if (selected == HomeTab.ACCOUNTS.ordinal) {
                            {
                                AddAccountBarAction(add, backdrop) {
                                    if (canPage && !pager.isScrollInProgress) {
                                        if (search.visible) search.dismiss()
                                        add.open()
                                    }
                                }
                            }
                        } else {
                            null
                        },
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
                    .pagerGestureOverride(pager, fling, enabled = canSwipe && crossAxis)
                    .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier),
                userScrollEnabled = canSwipe && !crossAxis,
                pageNestedScrollConnection = if (crossAxis) {
                    PagerGestureNestedScrollConnection
                } else {
                    PagerDefaults.pageNestedScrollConnection(pager, Orientation.Horizontal)
                },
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
        if (rail != null) {
            GlassNavigationRail(
                items = items, selectedIndex = selected, onSelect = select, backdrop = backdrop, state = rail,
                modifier = navigation.windowInsetsPadding(aligned.exclude(WindowInsets(bottom = GlassNavigationRailDefaults.Margin))),
                defaultWindowInsetsPadding = false,
                expandContentDescription = stringResource(Res.string.expand_rail),
                collapseContentDescription = stringResource(Res.string.collapse_rail),
            )
        }
    }
}
