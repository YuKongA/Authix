package top.yukonga.authix.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.otp.Otp
import top.yukonga.authix.otp.codeAt
import top.yukonga.authix.otp.remainingSeconds
import top.yukonga.authix.resources.Res
import top.yukonga.authix.resources.account_add
import top.yukonga.authix.resources.account_all
import top.yukonga.authix.resources.account_cancel_transfer
import top.yukonga.authix.resources.account_choose_image
import top.yukonga.authix.resources.account_copy
import top.yukonga.authix.resources.account_days_left
import top.yukonga.authix.resources.account_empty
import top.yukonga.authix.resources.account_empty_hint
import top.yukonga.authix.resources.account_file_import
import top.yukonga.authix.resources.account_hours_left
import top.yukonga.authix.resources.account_manage
import top.yukonga.authix.resources.account_manual
import top.yukonga.authix.resources.account_migration_hint
import top.yukonga.authix.resources.account_migration_progress
import top.yukonga.authix.resources.account_minutes_left
import top.yukonga.authix.resources.account_no_matches
import top.yukonga.authix.resources.account_reorder
import top.yukonga.authix.resources.account_scan_image
import top.yukonga.authix.resources.account_search
import top.yukonga.authix.resources.account_search_all
import top.yukonga.authix.resources.account_search_group_hint
import top.yukonga.authix.resources.account_search_hint
import top.yukonga.authix.resources.account_search_retry
import top.yukonga.authix.resources.account_seconds_left
import top.yukonga.authix.resources.account_title
import top.yukonga.authix.resources.group_name
import top.yukonga.authix.resources.import_backup
import top.yukonga.authix.resources.next_code_description
import top.yukonga.authix.resources.scan_qr
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.ui.transfer.ResumeFile
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassFloatingActionButton
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationRailDefaults
import top.yukonga.miuix.kmp.glass.GlassScrollableTabRow
import top.yukonga.miuix.kmp.glass.GlassSearchOverlay
import top.yukonga.miuix.kmp.glass.GlassSearchOverlayDefaults
import top.yukonga.miuix.kmp.glass.glassSearchBarTransition
import top.yukonga.miuix.kmp.glass.rememberGlassSearchBarAlpha
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Backup
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Image
import top.yukonga.miuix.kmp.icon.symbol.Import
import top.yukonga.miuix.kmp.icon.symbol.Key
import top.yukonga.miuix.kmp.icon.symbol.Scan
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Sort
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollHorizontal
import top.yukonga.miuix.kmp.utils.overScrollVertical
import kotlin.time.Clock
import androidx.compose.ui.graphics.lerp as lerpColor

@Composable
internal fun AccountsScreen(state: AuthixState, transfers: TransferHost, add: ModalFocus, search: ModalFocus) {
    val interactive = state.display == AppDisplay.FOREGROUND
    val home = LocalHomeInsets.current
    val rail = home?.rail
    val hasRail = rail != null
    val searching = search.visible
    val accounts = state.accounts
    val groups = remember(accounts) { accounts.map { it.group }.filter { it.isNotEmpty() }.distinct() }
    val group = state.selectedGroup
    val selected = if (group == null) 0 else groups.indexOf(group) + 1
    val filtered = remember(accounts, group) { if (group == null) accounts else accounts.filter { it.group == group } }
    val scroll = MiuixScrollBehavior()
    // Don't follow the old first account down the list after a reorder.
    val list = key(filtered.firstOrNull()?.id) { rememberLazyGridState() }
    val blur = LocalPageBackdrop.current != null
    val searchAlpha = rememberGlassSearchBarAlpha(searching)
    val safe = safeInsets()
    val horizontal = safe.only(WindowInsetsSides.Horizontal)
    val pageHorizontal = (if (rail == null) safe else safe.add(home)).only(WindowInsetsSides.Horizontal)
    val searchTop = home?.searchTop ?: { 0.dp }
    val background = search.background().then(add.background())
    // A keyed list preserves its visible account when a notice is inserted before it.
    LaunchedEffect(state.onAccounts, state.error, state.progress, state.fileWaiting) {
        if (state.onAccounts && (state.error != null || state.progress != null || state.fileWaiting)) {
            list.animateScrollToItem(0)
        }
    }
    Box(Modifier.fillMaxSize()) {
        GlassPage(
            title = stringResource(Res.string.account_title),
            scrolled = list.canScrollBackward,
            scroll = scroll,
            modifier = Modifier.graphicsLayer { alpha = searchAlpha.value }.then(background),
            barModifier = Modifier.glassSearchBarTransition(searching, blur) { 1f },
            actions = {
                if (accounts.isNotEmpty()) {
                    BarAction(
                        MiuixIcons.Symbol.Search,
                        stringResource(Res.string.account_search),
                        onClick = { if (state.onAccounts) search.open() },
                        modifier = Modifier.focusRequester(search.trigger),
                    )
                }
                if (accounts.size > 1) {
                    BarAction(
                        MiuixIcons.Symbol.Sort,
                        stringResource(Res.string.account_reorder),
                        onClick = { if (state.onAccounts) state.go(Page.REORDER) },
                    )
                }
            },
            tabs = { bars ->
                if (interactive && groups.isNotEmpty()) {
                    val tabsFloating by remember(list, scroll) {
                        derivedStateOf { list.canScrollBackward || scroll.state.overscrollOffset < -1f }
                    }
                    val all = stringResource(Res.string.account_all)
                    // Prefix every user group on collision, including groups already named “Group: All”.
                    val labels = if (all in groups) {
                        buildList(groups.size + 1) {
                            add(all)
                            for (name in groups) add(stringResource(Res.string.group_name, name))
                        }
                    } else {
                        remember(groups, all) { listOf(all) + groups }
                    }
                    // GlassScrollableTabRow owns its horizontalScroll and draws shadows outside its layout box;
                    // expand the clip bounds of overScrollHorizontal vertically so tab shadows are not clipped.
                    CompositionLocalProvider(LocalOverscrollFactory provides null) {
                        val shadowPadding = 20.dp
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, bottom = 12.dp)
                                .layout { measurable, constraints ->
                                    val pad = shadowPadding.roundToPx()
                                    val placeable = measurable.measure(constraints.copy(minHeight = 0).offset(vertical = pad * 2))
                                    val height = (placeable.height - pad * 2).coerceAtLeast(0)
                                    layout(placeable.width, height) {
                                        placeable.placeRelative(0, -pad)
                                    }
                                }
                                .overScrollHorizontal()
                                .padding(vertical = shadowPadding),
                        ) {
                            GlassScrollableTabRow(
                                tabs = labels,
                                selectedIndex = selected,
                                backdrop = bars,
                                onSelect = {
                                    state.selectGroup(groups.getOrNull(it - 1))
                                    list.requestScrollToItem(0)
                                },
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                surfaceAlpha = if (tabsFloating) 1f else 0f,
                                shadow = if (bars != null || tabsFloating) GlassShadows.Float else null,
                            )
                        }
                    }
                }
            },
            floating = { bars ->
                if (hasRail) {
                    AddAccountButton(
                        add,
                        bars,
                        onClick = { if (interactive && state.onAccounts && !state.busy) add.open() },
                        modifier = Modifier.windowInsetsPadding(horizontal).padding(end = 8.dp, bottom = 12.dp),
                    )
                }
            },
        ) { padding ->
            if (!interactive && accounts.isNotEmpty()) {
                Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                    AuthixMark(size = 88.dp)
                }
            } else {
                CodeList(
                    filtered,
                    state,
                    list,
                    padding,
                    active = interactive && !searching && state.onAccounts,
                    modifier = Modifier.pageScroll(scroll),
                    extraTop = if (groups.isNotEmpty()) 0.dp else 12.dp,
                    header = {
                        AnimatedNoticeVisibility(visible = state.fileWaiting, label = "AccountsResumeFile") {
                            ResumeFile(state, Modifier.padding(bottom = 12.dp))
                        }
                        AnimatedNoticeVisibility(visible = state.progress != null, label = "AccountsMigrationProgress") {
                            MigrationProgress(state, transfers, Modifier.padding(bottom = 12.dp))
                        }
                        ErrorBanner(
                            message = if (state.onAccounts) state.error else null,
                            modifier = Modifier.padding(bottom = 12.dp),
                        ) { state.error = null }
                    },
                )
            }
        }
        if (interactive) {
            AddAccountSheet(add, state, transfers)
            // The library owns the search text. Do not put account names or searches in saved state.
            CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
                val results = rememberLazyGridState()
                val resultBounce = remember { mutableFloatStateOf(0f) }
                val hasSearchContent = remember { mutableStateOf(false) }
                val top = remember(safe) {
                    safe.union(WindowInsets(top = GlassNavigationRailDefaults.MinTopInset)).only(WindowInsetsSides.Top)
                }
                val bottom = (if (home == null) safe else safe.union(home)).only(WindowInsetsSides.Bottom)
                val searchResultExtraTop = 12.dp
                val searchBarSpace = GlassSearchOverlayDefaults.BarHeight + GlassSearchOverlayDefaults.VerticalPadding * 2
                GlassSearchOverlay(
                    expanded = searching,
                    onDismissRequest = search::dismiss,
                    scrollMaterialThreshold = GlassSearchOverlayDefaults.VerticalPadding + searchResultExtraTop,
                    label = stringResource(if (group == null) Res.string.account_search_hint else Res.string.account_search_group_hint),
                    topInsets = top,
                    searchTopPadding = searchTop,
                    horizontalInsetsModifier = Modifier.windowInsetsPadding(pageHorizontal),
                    blurEnabled = blur,
                    scrollOffset = {
                        when {
                            !hasSearchContent.value || results.layoutInfo.totalItemsCount == 0 -> 0f
                            results.firstVisibleItemIndex > 0 -> Float.MAX_VALUE
                            else -> (results.firstVisibleItemScrollOffset - resultBounce.floatValue).coerceAtLeast(0f)
                        }
                    },
                ) { query ->
                    // GlassSearchOverlay keeps the result slot composed until the exit animation has finished.
                    DisposableEffect(search) {
                        onDispose { search.finishExit(returnFocus = !search.visible && state.onAccounts) }
                    }
                    val term = query.trim()
                    val matches = remember(filtered, term) {
                        if (term.isEmpty()) emptyList() else filtered.filter { it.matches(term, null) }
                    }
                    SideEffect { hasSearchContent.value = matches.isNotEmpty() }
                    LaunchedEffect(term) { results.scrollToItem(0) }
                    val safeTopPadding = top.asPaddingValues()
                    val resultBottomPadding = bottom.asPaddingValues()
                    val padding = remember(safeTopPadding, resultBottomPadding, searchTop, searchBarSpace) {
                        object : PaddingValues {
                            override fun calculateLeftPadding(layoutDirection: LayoutDirection) = 0.dp
                            override fun calculateRightPadding(layoutDirection: LayoutDirection) = 0.dp
                            override fun calculateTopPadding() = safeTopPadding.calculateTopPadding() + searchTop() + searchBarSpace
                            override fun calculateBottomPadding() = resultBottomPadding.calculateBottomPadding()
                        }
                    }
                    Box(Modifier.fillMaxSize().windowInsetsPadding(pageHorizontal), Alignment.TopCenter) {
                        CodeList(
                            matches,
                            state,
                            results,
                            padding,
                            modifier = Modifier.overScrollVertical(onOffsetChanged = { resultBounce.floatValue = it }),
                            active = searching && state.onAccounts,
                            extraTop = searchResultExtraTop,
                        ) {
                            if (term.isNotEmpty()) {
                                Text(
                                    stringResource(Res.string.account_no_matches),
                                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                    style = MiuixTheme.textStyles.subtitle,
                                    fontWeight = FontWeight.Medium,
                                )
                                if (group == null) {
                                    Hint(stringResource(Res.string.account_search_retry))
                                } else {
                                    TextButton(stringResource(Res.string.account_search_all), {
                                        state.selectGroup(null)
                                        list.requestScrollToItem(0)
                                        results.requestScrollToItem(0)
                                    })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AddAccountBarAction(focus: ModalFocus, backdrop: LayerBackdrop?, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val showFocusRing = focused && LocalInputModeManager.current.inputMode == InputMode.Keyboard
    GlassIconButton(
        onClick = onClick,
        backdrop = backdrop,
        size = GlassNavigationBarDefaults.Height,
        material = GlassNavigationBarDefaults.material(),
        stroke = GlassNavigationBarDefaults.stroke(),
        shadow = GlassShadows.Float,
        fill = MiuixTheme.colorScheme.surfaceContainer,
        modifier = Modifier.focusRequester(focus.trigger).onFocusChanged { focused = it.isFocused }
            .then(if (showFocusRing) Modifier.border(2.dp, MiuixTheme.colorScheme.onSurface, CircleShape) else Modifier),
    ) {
        Symbol(MiuixIcons.Symbol.Add, stringResource(Res.string.account_add), Modifier.size(28.dp), tint = MiuixTheme.colorScheme.onSurface)
    }
}

@Composable
internal fun AddAccountButton(focus: ModalFocus, backdrop: LayerBackdrop?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val showFocusRing = focused && LocalInputModeManager.current.inputMode == InputMode.Keyboard
    GlassFloatingActionButton(
        onClick = onClick,
        backdrop = backdrop,
        modifier = modifier.focusRequester(focus.trigger).onFocusChanged { focused = it.isFocused }
            .then(if (showFocusRing) Modifier.border(2.dp, MiuixTheme.colorScheme.onSurface, CircleShape) else Modifier),
    ) {
        Symbol(MiuixIcons.Symbol.Add, stringResource(Res.string.account_add), Modifier.size(26.dp), tint = MiuixTheme.colorScheme.onPrimary)
    }
}

@Composable
private fun AddAccountSheet(focus: ModalFocus, state: AuthixState, host: TransferHost) {
    fun choose(action: () -> Unit) {
        if (!focus.visible || state.busy || !state.onAccounts) return
        focus.dismiss()
        action()
    }
    val scene = LocalPageBackdrop.current
    val scroll = rememberScrollState()
    val bounce = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(focus.visible) { if (focus.visible) scroll.scrollTo(0) }
    GlassBottomSheet(
        show = focus.visible,
        title = stringResource(Res.string.account_add),
        backdrop = scene,
        progressiveBlur = scene != null,
        scrollOffset = { scroll.value - bounce.floatValue },
        onDismissRequest = focus::dismiss,
        onDismissFinished = { focus.finishExit(returnFocus = state.onAccounts) },
    ) { padding ->
        val bottom = safeInsets().only(WindowInsetsSides.Bottom)
        focus.Panel(Modifier.windowInsetsPadding(bottom), scroll, onOffsetChanged = { bounce.floatValue = it }) {
            GlassCard(Modifier.fillMaxWidth().padding(padding).padding(bottom = 12.dp)) {
                if (host.supportsCamera) {
                    ArrowPreference(
                        stringResource(Res.string.scan_qr),
                        modifier = Modifier.focusRequester(focus.first),
                        enabled = focus.visible,
                        startAction = { SheetIcon(MiuixIcons.Symbol.Scan) },
                        onClick = { choose(host::requestCamera) },
                    )
                }
                ArrowPreference(
                    stringResource(Res.string.account_scan_image),
                    modifier = if (!host.supportsCamera) Modifier.focusRequester(focus.first) else Modifier,
                    enabled = focus.visible,
                    startAction = { SheetIcon(MiuixIcons.Symbol.Image, size = 22.dp, weight = 360f) },
                    onClick = { choose(host::chooseImage) },
                )
                ArrowPreference(
                    stringResource(Res.string.account_manual),
                    enabled = focus.visible,
                    modifier = if (state.progress != null) Modifier.focusRequester(focus.last) else Modifier,
                    startAction = { SheetIcon(MiuixIcons.Symbol.Edit) },
                    onClick = { choose { state.edit(null) } },
                )
                ArrowPreference(
                    stringResource(Res.string.import_backup),
                    enabled = focus.visible && state.progress == null,
                    startAction = { SheetIcon(MiuixIcons.Symbol.Backup) },
                    onClick = { choose(host::openBackup) },
                )
                ArrowPreference(
                    stringResource(Res.string.account_file_import),
                    enabled = focus.visible && state.progress == null,
                    modifier = if (state.progress == null) Modifier.focusRequester(focus.last) else Modifier,
                    startAction = { SheetIcon(MiuixIcons.Symbol.Import) },
                    onClick = { choose(host::openAccounts) },
                )
            }
        }
    }
}

@Composable
private fun SheetIcon(icon: VariableSymbol, size: Dp = 24.dp, weight: Float = icon.defaultWeight) {
    // BasicComponent already inserts 8.dp after startAction.
    Box(Modifier.padding(end = 6.dp).size(24.dp), Alignment.Center) {
        Symbol(icon, null, Modifier.size(size), weight = weight, tint = MiuixTheme.colorScheme.primary)
    }
}

@Composable
private fun MigrationProgress(state: AuthixState, transfers: TransferHost, modifier: Modifier = Modifier) {
    val batch = state.progress ?: return
    val animatedProgress by animateFloatAsState(
        targetValue = batch.received.toFloat() / batch.total.coerceAtLeast(1),
        animationSpec = tween(durationMillis = 280, easing = NoticeEaseOut),
        label = "migrationProgress",
    )
    NoticeCard(
        tone = NoticeTone.INFO,
        modifier = modifier,
        title = stringResource(Res.string.account_migration_progress, batch.received, batch.total),
        body = stringResource(Res.string.account_migration_hint),
    ) {
        LinearProgressIndicator(
            progress = { animatedProgress },
            modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
        )
        Row(
            Modifier.overScrollHorizontal().horizontalScroll(rememberScrollState(), overscrollEffect = null),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (transfers.supportsCamera) {
                TextButton(stringResource(Res.string.scan_qr), transfers::requestCamera, colors = ButtonDefaults.textButtonColorsPrimary())
            }
            TextButton(
                stringResource(Res.string.account_choose_image),
                transfers::chooseImage,
                colors = if (transfers.supportsCamera) ButtonDefaults.textButtonColors() else ButtonDefaults.textButtonColorsPrimary(),
            )
            TextButton(stringResource(Res.string.account_cancel_transfer), state::cancelBatch)
        }
    }
}

@Composable
private fun CodeList(
    accounts: List<Account>,
    state: AuthixState,
    list: LazyGridState,
    padding: PaddingValues,
    active: Boolean,
    modifier: Modifier = Modifier,
    extraTop: Dp = 12.dp,
    header: (@Composable () -> Unit)? = null,
    emptyContent: @Composable () -> Unit = {
        Box(Modifier.size(84.dp).background(MiuixTheme.colorScheme.primary.copy(alpha = .1f), CircleShape), Alignment.Center) {
            Symbol(MiuixIcons.Symbol.Key, null, Modifier.size(42.dp), tint = MiuixTheme.colorScheme.primary)
        }
        Text(stringResource(Res.string.account_empty), style = MiuixTheme.textStyles.subtitle, fontWeight = FontWeight.Medium)
        Hint(stringResource(Res.string.account_empty_hint))
    },
) {
    val tick = produceState(Clock.System.now().toEpochMilliseconds(), active, accounts.isEmpty()) {
        if (!active || accounts.isEmpty()) return@produceState
        while (true) {
            val now = Clock.System.now().toEpochMilliseconds()
            value = now
            delay(1000 - now.mod(1000L))
        }
    }
    val copyCode = stringResource(Res.string.account_copy)
    val manage = stringResource(Res.string.account_manage)
    val extraBottom = if (header != null && LocalHomeInsets.current?.rail != null) 108.dp else 16.dp
    val listBottomPadding = if (accounts.isNotEmpty()) (extraBottom - 12.dp).coerceAtLeast(0.dp) else extraBottom
    val contentPadding = remember(padding, extraTop, listBottomPadding) {
        object : PaddingValues {
            override fun calculateLeftPadding(layoutDirection: LayoutDirection) = 12.dp
            override fun calculateRightPadding(layoutDirection: LayoutDirection) = 12.dp
            override fun calculateTopPadding() = padding.calculateTopPadding() + extraTop
            override fun calculateBottomPadding() = padding.calculateBottomPadding() + listBottomPadding
        }
    }
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val twoColumns = maxWidth >= 720.dp
        val columns = if (twoColumns) 2 else 1
        val maxContentWidth = if (twoColumns) 1040.dp else 720.dp
        val emptyMinHeight = (maxHeight - padding.calculateTopPadding() - extraTop - padding.calculateBottomPadding() - extraBottom)
            .coerceAtLeast(240.dp)
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.widthIn(max = maxContentWidth).fillMaxSize().consumeWindowInsets(padding),
            state = list,
            overscrollEffect = null,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.Top,
            contentPadding = contentPadding,
        ) {
            if (header != null) {
                item(key = "accounts-header", span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.fillMaxWidth()) { header() }
                }
            }
            if (accounts.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        Modifier.fillMaxWidth().heightIn(min = emptyMinHeight),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                    ) { emptyContent() }
                }
            }
            items(accounts, key = { it.id }) { account ->
                val otp = account.otp
                val copyEnabled = state.tapToCopy
                Card(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                        .pointerInput(active, account.id) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                                        if (active) state.edit(account.id)
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            }
                        }
                        .semantics {
                            if (copyEnabled) {
                                onClick(label = copyCode, action = null)
                                onLongClick(label = manage, action = null)
                            } else {
                                onClick(label = manage, action = null)
                            }
                        },
                    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    onClick = { if (active) if (copyEnabled) state.copy(account) else state.edit(account.id) },
                    onLongPress = if (copyEnabled) ({ if (active) state.edit(account.id) }) else null,
                    showIndication = true,
                ) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 46.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (state.showIcons) {
                            AccountIcon(otp, state.iconPacks)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                otp.issuer.ifEmpty { otp.name },
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (otp.issuer.isNotEmpty()) {
                                Text(
                                    otp.name,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        CodeBadge(otp, { tick.value }, active, showNext = state.showNextCode)
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeBadge(otp: Otp, nowProvider: () -> Long, active: Boolean, showNext: Boolean) {
    val now = nowProvider()
    val window = now / 1000 / otp.period
    val left = otp.remainingSeconds(now)
    val wantPreview = showNext && left <= 10
    var currentCode by remember(otp) { mutableStateOf("") }
    var outgoingCode by remember(otp) { mutableStateOf("") }
    var promoted by remember(otp) { mutableStateOf(false) }
    var nextCode by remember(otp) { mutableStateOf("") }
    var nextWindow by remember(otp) { mutableLongStateOf(-1L) }
    val swap = remember(otp) { Animatable(1f) }
    val preview = remember(otp) { Animatable(0f) }

    LaunchedEffect(otp, window, wantPreview) {
        if (wantPreview && nextWindow != window + 1) {
            val nextMillis = (window + 1) * otp.period * 1000L
            nextCode = withContext(Dispatchers.Default) { otp.codeAt(nextMillis) }
                .chunked(otp.digits / 2).joinToString(" ")
            nextWindow = window + 1
        }
    }

    val previewVisible = wantPreview && nextWindow == window + 1 && nextCode.isNotEmpty()

    LaunchedEffect(otp, window) {
        val fromPreview = preview.value > 0.01f && nextWindow == window && nextCode.isNotEmpty()
        val fresh = if (nextWindow == window && nextCode.isNotEmpty()) {
            nextCode
        } else {
            withContext(Dispatchers.Default) { otp.codeAt(now) }
                .chunked(otp.digits / 2).joinToString(" ")
        }
        if (currentCode.isEmpty()) {
            currentCode = fresh
            outgoingCode = ""
            promoted = false
            swap.snapTo(1f)
        } else if (fresh != currentCode) {
            outgoingCode = currentCode
            currentCode = fresh
            promoted = fromPreview
            if (fromPreview) {
                preview.snapTo(0f)
                nextCode = ""
                nextWindow = -1L
            }
            swap.snapTo(0f)
            swap.animateTo(1f, tween(if (fromPreview) 360 else 280, easing = FastOutSlowInEasing))
            outgoingCode = ""
            promoted = false
        }
    }

    LaunchedEffect(previewVisible) {
        if (previewVisible) {
            preview.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
        } else if (!wantPreview && nextWindow != window) {
            preview.animateTo(0f, tween(260, easing = FastOutSlowInEasing))
        }
    }

    val compact = otp.period <= 99
    val progress = remember(otp) { Animatable(left.toFloat() / otp.period) }
    var lastWindow by remember(otp) { mutableLongStateOf(window) }
    var wasActive by remember(otp) { mutableStateOf(false) }
    LaunchedEffect(active, otp.period, window, if (compact) 0 else left) {
        val periodMillis = otp.period * 1000L
        val windowStart = window * periodMillis
        val current = Clock.System.now().toEpochMilliseconds().coerceAtLeast(windowStart)
        val remaining = (windowStart + periodMillis - current).coerceIn(0L, periodMillis)
        val rollover = active && wasActive && window != lastWindow && remaining > periodMillis - 2000L
        lastWindow = window
        wasActive = active
        if (!active || remaining <= 0L) {
            progress.snapTo(remaining.toFloat() / periodMillis)
            return@LaunchedEffect
        }
        if (rollover) {
            val refillMs = 320L.coerceAtMost(remaining)
            val refillTarget = ((remaining - refillMs).toFloat() / periodMillis).coerceAtLeast(0f)
            progress.animateTo(
                targetValue = refillTarget,
                animationSpec = tween(durationMillis = refillMs.toInt(), easing = FastOutSlowInEasing),
            )
        } else {
            progress.snapTo(remaining.toFloat() / periodMillis)
        }
        val after = (windowStart + periodMillis - Clock.System.now().toEpochMilliseconds()).coerceIn(0L, periodMillis)
        if (after <= 0L) return@LaunchedEffect
        if (compact) {
            progress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = after.toInt(), easing = LinearEasing),
            )
        } else {
            val nowMs = Clock.System.now().toEpochMilliseconds().coerceAtLeast(windowStart)
            val stepMillis = (1000L - nowMs.mod(1000L)).coerceAtMost(after)
            val target = ((after - stepMillis).toFloat() / periodMillis).coerceAtLeast(0f)
            progress.animateTo(
                targetValue = target,
                animationSpec = tween(durationMillis = stepMillis.toInt(), easing = LinearEasing),
            )
        }
    }
    val primaryColor = MiuixTheme.colorScheme.primary
    val errorColor = MiuixTheme.colorScheme.error
    val mutedColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val color by animateColorAsState(
        targetValue = if (left <= 5) errorColor else primaryColor,
        animationSpec = tween(300),
        label = "otpColor",
    )
    val remaining = remainingLabel(left, compact)
    val codeStyle = MiuixTheme.textStyles.title2.copy(
        fontSize = if (otp.digits > 6) 21.sp else 26.sp,
        lineHeight = if (otp.digits > 6) 26.sp else 31.sp,
        fontFeatureSettings = "tnum",
    )
    val codeLetterSpacing = if (otp.digits > 6) 0.6.sp else 1.sp
    val nextScale = if (otp.digits > 6) 0.62f else 0.56f
    val rightCenter = TransformOrigin(1f, 0.5f)
    val timerStyle = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(horizontalAlignment = Alignment.End) {
            Box(
                modifier = Modifier.height(46.dp).clipToBounds(),
                contentAlignment = Alignment.CenterEnd,
            ) {
                if (outgoingCode.isNotEmpty()) {
                    Text(
                        outgoingCode,
                        modifier = Modifier.clearAndSetSemantics { }.graphicsLayer {
                            val s = swap.value
                            val scale = if (promoted) lerp(0.78f, 0.68f, s) else 1f
                            transformOrigin = rightCenter
                            scaleX = scale
                            scaleY = scale
                            translationY = if (promoted) lerp(-8.5.dp.toPx(), -20.dp.toPx(), s) else lerp(0f, -12.dp.toPx(), s)
                            alpha = (1f - s * 1.45f).coerceIn(0f, 1f)
                        },
                        color = if (promoted) errorColor else color,
                        maxLines = 1,
                        softWrap = false,
                        letterSpacing = codeLetterSpacing,
                        fontWeight = FontWeight.SemiBold,
                        style = codeStyle,
                    )
                }
                Text(
                    currentCode,
                    modifier = Modifier.graphicsLayer {
                        val p = preview.value
                        val s = swap.value
                        val restedScale = lerp(1f, 0.78f, p)
                        val restedY = lerp(0f, -8.5.dp.toPx(), p)
                        val scale = if (promoted) lerp(nextScale, restedScale, s) else restedScale
                        transformOrigin = rightCenter
                        scaleX = scale
                        scaleY = scale
                        translationY = if (promoted) lerp(11.5.dp.toPx(), restedY, s) else lerp(12.dp.toPx(), restedY, s)
                        alpha = if (promoted || outgoingCode.isEmpty()) 1f else ((s - 0.15f) / 0.85f).coerceIn(0f, 1f)
                    },
                    color = if (promoted) lerpColor(mutedColor, primaryColor, swap.value) else color,
                    maxLines = 1,
                    softWrap = false,
                    letterSpacing = codeLetterSpacing,
                    fontWeight = FontWeight.SemiBold,
                    style = codeStyle,
                )
                if (nextCode.isNotEmpty() && (previewVisible || preview.value > 0.001f)) {
                    val nextDescription = stringResource(Res.string.next_code_description, nextCode)
                    Text(
                        nextCode,
                        modifier = (
                            if (previewVisible) {
                                Modifier.semantics { contentDescription = nextDescription }
                            } else {
                                Modifier.clearAndSetSemantics { }
                            }
                            ).graphicsLayer {
                            val p = preview.value
                            val scale = lerp(nextScale * 0.9f, nextScale, p)
                            transformOrigin = rightCenter
                            scaleX = scale
                            scaleY = scale
                            translationY = lerp(20.dp.toPx(), 11.5.dp.toPx(), p)
                            alpha = p
                        },
                        color = mutedColor,
                        maxLines = 1,
                        softWrap = false,
                        letterSpacing = codeLetterSpacing,
                        fontWeight = FontWeight.Medium,
                        style = codeStyle,
                    )
                }
            }
            if (!compact) Text(remaining, color = color, style = timerStyle, maxLines = 1)
        }
        Box(
            Modifier.size(26.dp).clearAndSetSemantics {
                if (compact) contentDescription = remaining
            },
            Alignment.Center,
        ) {
            Canvas(Modifier.size(24.dp)) {
                val stroke = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(color.copy(alpha = .14f), style = stroke)
                val sweep = 360f * progress.value
                if (sweep > 0f) drawArc(color, -90f, sweep, false, style = stroke)
            }
            if (compact) {
                CountdownNumber(
                    value = left,
                    resetKey = otp,
                    color = color,
                    style = timerStyle.copy(fontSize = 10.5.sp, lineHeight = 12.sp),
                    blurEnabled = LocalPageBackdrop.current != null,
                )
            }
        }
    }
}

@Composable
private fun CountdownNumber(
    value: Int,
    resetKey: Any,
    color: Color,
    style: TextStyle,
    blurEnabled: Boolean,
) {
    var current by remember(resetKey) { mutableIntStateOf(value) }
    var previous by remember(resetKey) { mutableIntStateOf(value) }
    val progress = remember(resetKey) { Animatable(1f) }

    LaunchedEffect(resetKey, value) {
        if (value != current) {
            previous = current
            current = value
            progress.snapTo(0f)
            val duration = if (value > previous) 280 else 240
            progress.animateTo(1f, tween(durationMillis = duration, easing = FastOutSlowInEasing))
            previous = current
        }
    }

    val currentText = current.toString()
    val previousText = previous.toString()
    val animating = previous != current
    val rollover = current > previous

    if (animating && previousText.length != currentText.length) {
        BlurSwapText(
            outgoing = previousText,
            incoming = currentText,
            progress = progress::value,
            rollover = rollover,
            blurEnabled = blurEnabled,
            color = color,
            style = style,
        )
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            for (i in currentText.indices) {
                val incomingDigit = currentText[i].toString()
                if (animating && previousText[i] != currentText[i]) {
                    BlurSwapText(
                        outgoing = previousText[i].toString(),
                        incoming = incomingDigit,
                        progress = progress::value,
                        rollover = rollover,
                        blurEnabled = blurEnabled,
                        color = color,
                        style = style,
                    )
                } else {
                    Text(
                        incomingDigit,
                        color = color,
                        style = style,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun BlurSwapText(
    outgoing: String,
    incoming: String,
    progress: () -> Float,
    rollover: Boolean,
    blurEnabled: Boolean,
    color: Color,
    style: TextStyle,
) {
    val maxBlur = 2.4.dp
    Box(contentAlignment = Alignment.Center) {
        Text(
            outgoing,
            modifier = Modifier.graphicsLayer {
                val p = progress()
                val scale = lerp(1f, 0.82f, p)
                scaleX = scale
                scaleY = scale
                alpha = (1f - p * 1.15f).coerceIn(0f, 1f)
                val blur = if (blurEnabled) p * maxBlur.toPx() else 0f
                renderEffect = if (blur > 0.25f) BlurEffect(blur, blur, TileMode.Decal) else null
            },
            color = color,
            style = style,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
        )
        Text(
            incoming,
            modifier = Modifier.graphicsLayer {
                val p = progress()
                val scale = lerp(if (rollover) 0.78f else 0.86f, 1f, p)
                scaleX = scale
                scaleY = scale
                alpha = ((p - 0.08f) / 0.92f).coerceIn(0f, 1f)
                val blur = if (blurEnabled) (1f - p) * maxBlur.toPx() else 0f
                renderEffect = if (blur > 0.25f) BlurEffect(blur, blur, TileMode.Decal) else null
            },
            color = color,
            style = style,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
        )
    }
}

internal data class RemainingTime(val days: Int?, val hours: Int?, val minutes: Int?, val seconds: Int)

internal fun remainingTime(seconds: Int) = RemainingTime(
    days = if (seconds >= 86400) seconds / 86400 else null,
    hours = if (seconds >= 3600) seconds / 3600 % 24 else null,
    minutes = if (seconds >= 60) seconds / 60 % 60 else null,
    seconds = seconds % 60,
)

@Composable
private fun remainingLabel(seconds: Int, compact: Boolean): String {
    val time = if (compact) null else remainingTime(seconds)
    return when {
        time?.minutes == null -> pluralStringResource(Res.plurals.account_seconds_left, seconds, seconds)
        time.hours == null -> stringResource(Res.string.account_minutes_left, time.minutes, time.seconds)
        time.days == null -> stringResource(Res.string.account_hours_left, time.hours, time.minutes, time.seconds)
        else -> stringResource(Res.string.account_days_left, time.days, time.hours, time.minutes, time.seconds)
    }
}
