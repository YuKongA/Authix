package top.yukonga.authix.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.otp.Otp
import top.yukonga.authix.otp.codeAt
import top.yukonga.authix.otp.remainingSeconds
import top.yukonga.authix.resources.*
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.ui.transfer.ResumeFile
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollHorizontal
import top.yukonga.miuix.kmp.utils.overScrollVertical
import kotlin.time.Clock

@Composable
internal fun AccountsScreen(state: AuthixState, transfers: TransferHost, add: ModalFocus, search: ModalFocus) {
    val interactive = state.display == AppDisplay.FOREGROUND
    val hasRail = LocalHomeInsets.current?.rail != null
    val searching = search.visible
    val accounts = state.accounts
    val groups = remember(accounts) { accounts.map { it.group }.filter { it.isNotEmpty() }.distinct() }
    val group = state.selectedGroup
    val selected = if (group == null) 0 else groups.indexOf(group) + 1
    val filtered = remember(accounts, group) { if (group == null) accounts else accounts.filter { it.group == group } }
    val scroll = MiuixScrollBehavior()
    // Don't follow the old first account down the list after a reorder.
    val list = key(filtered.firstOrNull()?.id) { rememberLazyListState() }
    val blur = LocalPageBackdrop.current != null
    val searchAlpha = rememberGlassSearchBarAlpha(searching)
    val safe = safeInsets()
    val horizontal = safe.only(WindowInsetsSides.Horizontal)
    val background = search.background().then(add.background())
    // A keyed list preserves its visible account when a notice is inserted before it.
    LaunchedEffect(state.onAccounts, state.error, state.progress, state.fileWaiting) {
        if (state.onAccounts && (state.error != null || state.progress != null || state.fileWaiting)) {
            list.scrollToItem(0)
        }
    }
    GlassPage(
        title = stringResource(Res.string.account_title),
        scrolled = list.canScrollBackward,
        scroll = scroll,
        modifier = background,
        barModifier = Modifier.glassSearchBarTransition(searching, blur) { searchAlpha.value },
        actions = {
            if (accounts.isNotEmpty()) {
                BarAction(MiuixIcons.Symbol.Search, stringResource(Res.string.account_search), Modifier.focusRequester(search.trigger)) {
                    if (state.onAccounts) search.open()
                }
            }
            if (accounts.size > 1) BarAction(MiuixIcons.Symbol.Sort1, stringResource(Res.string.account_reorder)) {
                if (state.onAccounts) state.go(Page.REORDER)
            }
        },
        tabs = { bars ->
            if (interactive && groups.isNotEmpty()) {
                val all = stringResource(Res.string.account_all)
                // Prefix every user group on collision, including groups already named “Group: All”.
                val labels = if (all in groups) {
                    buildList(groups.size + 1) {
                        add(all)
                        for (name in groups) add(stringResource(Res.string.group_name, name))
                    }
                } else remember(groups, all) { listOf(all) + groups }
                // GlassScrollableTabRow owns its horizontalScroll and has no effect parameter.
                CompositionLocalProvider(LocalOverscrollFactory provides null) {
                    GlassScrollableTabRow(
                        tabs = labels, selectedIndex = selected, backdrop = bars,
                        onSelect = { state.selectGroup(groups.getOrNull(it - 1)); list.requestScrollToItem(0) },
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).overScrollHorizontal(),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                    )
                }
            }
        },
        floating = { bars ->
            if (hasRail && !searching) {
                AddAccountButton(add, bars, Modifier.windowInsetsPadding(horizontal).padding(end = 8.dp, bottom = 12.dp)) {
                    if (interactive && state.onAccounts && !state.busy) add.open()
                }
            }
        },
    ) { padding ->
        if (!interactive && accounts.isNotEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                Image(painterResource(Res.drawable.mark), null, Modifier.size(88.dp))
            }
        } else {
            CodeList(filtered, state, list, padding, Modifier.pageScroll(scroll),
                active = interactive && !searching && state.onAccounts, header = {
                    if (state.fileWaiting) ResumeFile(state)
                    if (state.progress != null) MigrationProgress(state, transfers)
                    if (state.onAccounts) ErrorText(state.error)
                })
        }
    }
    if (!interactive) return
    AddAccountSheet(add, state, transfers)
    // The library owns the search text. Do not put account names or searches in saved state.
    CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
        val results = rememberLazyListState()
        val resultBounce = remember { mutableFloatStateOf(0f) }
        val top = safe.only(WindowInsetsSides.Top)
        GlassSearchOverlay(
            expanded = searching,
            onDismissRequest = search::dismiss,
            label = stringResource(if (group == null) Res.string.account_search_hint else Res.string.account_search_group_hint),
            topInsets = top, horizontalInsetsModifier = Modifier.windowInsetsPadding(horizontal),
            blurEnabled = blur,
            scrollOffset = {
                when {
                    results.layoutInfo.totalItemsCount == 0 -> 0f
                    results.firstVisibleItemIndex > 0 -> Float.MAX_VALUE
                    else -> (results.firstVisibleItemScrollOffset - resultBounce.floatValue).coerceAtLeast(0f)
                }
            },
        ) { query ->
            // rc06 keeps the result slot composed until the exit animation has finished.
            DisposableEffect(search) {
                onDispose { search.finishExit(returnFocus = !search.visible && state.onAccounts) }
            }
            val term = query.trim()
            val matches = remember(filtered, term) {
                if (term.isEmpty()) emptyList() else filtered.filter { it.matches(term, null) }
            }
            LaunchedEffect(term) { results.scrollToItem(0) }
            val padding = PaddingValues(
                top = top.asPaddingValues().calculateTopPadding() + GlassSearchOverlayDefaults.BarHeight +
                    GlassSearchOverlayDefaults.VerticalPadding * 2,
                bottom = safe.asPaddingValues().calculateBottomPadding(),
            )
            Box(Modifier.fillMaxSize().windowInsetsPadding(horizontal), Alignment.TopCenter) {
                CodeList(matches, state, results, padding,
                    modifier = Modifier.overScrollVertical(onOffsetChanged = { resultBounce.floatValue = it }),
                    active = searching && state.onAccounts,
                ) {
                    if (term.isNotEmpty()) {
                        Text(stringResource(Res.string.account_no_matches), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            style = MiuixTheme.textStyles.subtitle, fontWeight = FontWeight.Medium)
                        if (group == null) Hint(stringResource(Res.string.account_search_retry))
                        else TextButton(stringResource(Res.string.account_search_all), {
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

@Composable
internal fun AddAccountButton(focus: ModalFocus, backdrop: LayerBackdrop?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    GlassFloatingActionButton(
        onClick = onClick, backdrop = backdrop,
        modifier = modifier.focusRequester(focus.trigger).onFocusChanged { focused = it.isFocused }
            .then(if (focused) Modifier.border(2.dp, MiuixTheme.colorScheme.onSurface, CircleShape) else Modifier),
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
        show = focus.visible, title = stringResource(Res.string.account_add), backdrop = scene, progressiveBlur = scene != null,
        scrollOffset = { scroll.value - bounce.floatValue },
        onDismissRequest = focus::dismiss,
        onDismissFinished = { focus.finishExit(returnFocus = state.onAccounts) },
    ) { padding ->
        val bottom = safeInsets().only(WindowInsetsSides.Bottom)
        focus.Panel(Modifier.windowInsetsPadding(bottom), scroll, onOffsetChanged = { bounce.floatValue = it }) {
            GlassCard(Modifier.fillMaxWidth().padding(padding).padding(bottom = 12.dp)) {
                ArrowPreference(stringResource(Res.string.scan_qr), summary = stringResource(Res.string.account_scan_hint),
                    modifier = Modifier.focusRequester(focus.first), enabled = focus.visible,
                    startAction = { SheetIcon(MiuixIcons.Symbol.Scan) }, onClick = { choose(host::requestCamera) })
                ArrowPreference(stringResource(Res.string.account_scan_image), enabled = focus.visible,
                    startAction = { SheetIcon(MiuixIcons.Symbol.Image) }, onClick = { choose(host::chooseImage) })
                ArrowPreference(stringResource(Res.string.account_manual), enabled = focus.visible,
                    modifier = if (state.progress != null) Modifier.focusRequester(focus.last) else Modifier,
                    startAction = { SheetIcon(MiuixIcons.Symbol.Edit) }, onClick = { choose { state.edit(null) } })
                ArrowPreference(stringResource(Res.string.import_backup), enabled = focus.visible && state.progress == null,
                    startAction = { SheetIcon(MiuixIcons.Symbol.Import) }, onClick = { choose(host::openBackup) })
                ArrowPreference(stringResource(Res.string.account_file_import), enabled = focus.visible && state.progress == null,
                    modifier = if (state.progress == null) Modifier.focusRequester(focus.last) else Modifier,
                    startAction = { SheetIcon(MiuixIcons.Symbol.Import) }, onClick = { choose(host::openAccounts) })
            }
        }
    }
}

@Composable
private fun SheetIcon(icon: VariableSymbol) {
    Symbol(icon, null, Modifier.padding(end = 14.dp).size(24.dp), tint = MiuixTheme.colorScheme.primary)
}

@Composable
private fun MigrationProgress(state: AuthixState, transfers: TransferHost) {
    val batch = state.progress ?: return
    Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
        Text(stringResource(Res.string.account_migration_progress, batch.received, batch.total), fontWeight = FontWeight.Medium)
        Hint(stringResource(Res.string.account_migration_hint))
        Row(Modifier.padding(top = 10.dp).overScrollHorizontal()
            .horizontalScroll(rememberScrollState(), overscrollEffect = null), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(stringResource(Res.string.scan_qr), transfers::requestCamera, colors = ButtonDefaults.textButtonColorsPrimary())
            TextButton(stringResource(Res.string.account_choose_image), transfers::chooseImage)
            TextButton(stringResource(Res.string.account_cancel_transfer), state::cancelBatch)
        }
    }
}

@Composable
private fun CodeList(
    accounts: List<Account>,
    state: AuthixState,
    list: LazyListState,
    padding: PaddingValues,
    modifier: Modifier = Modifier,
    active: Boolean,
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
    LazyColumn(
        modifier.widthIn(max = 660.dp).fillMaxSize().consumeWindowInsets(padding), state = list,
        overscrollEffect = null,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 4.dp,
            bottom = padding.calculateBottomPadding() + if (header != null && LocalHomeInsets.current?.rail != null) 108.dp else 16.dp,
        ),
    ) {
        if (header != null && (state.fileWaiting || state.progress != null || state.error != null)) {
            item { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { header() } }
        }
        if (accounts.isEmpty()) item {
            Column(
                Modifier.fillParentMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
            ) { emptyContent() }
        }
        items(accounts, key = { it.id }) { account ->
            val otp = account.otp
            Card(modifier = Modifier.fillMaxWidth().semantics {
                onClick(label = copyCode, action = null)
                onLongClick(label = manage, action = null)
            }, insideMargin = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                onClick = { if (active) state.copy(account) },
                onLongPress = { if (active) state.edit(account.id) }, showIndication = true) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(otp.issuer.ifEmpty { otp.name }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (otp.issuer.isNotEmpty()) Text(otp.name, style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton({ if (active) state.edit(account.id) }, Modifier.size(48.dp)) {
                        Symbol(MiuixIcons.Symbol.More, manage, Modifier.size(24.dp), tint = MiuixTheme.colorScheme.onSurface)
                    }
                }
                CodeLine(otp, tick)
            }
        }
    }
}

@Composable
private fun CodeLine(otp: Otp, tick: State<Long>) {
    val now = tick.value
    val window = now / 1000 / otp.period
    var code by remember(otp, window) { mutableStateOf("") }
    LaunchedEffect(otp, window) {
        code = withContext(Dispatchers.Default) { otp.codeAt(now) }.chunked(otp.digits / 2).joinToString(" ")
    }
    val left = otp.remainingSeconds(now)
    val color = if (left <= 5) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.primary
    val compact = otp.period <= 99
    val remaining = remainingLabel(left, compact)
    val timerStyle = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum")
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(code, Modifier.weight(1f), color = color, maxLines = 1, letterSpacing = 1.8.sp,
            fontWeight = FontWeight.SemiBold, style = MiuixTheme.textStyles.title1.copy(fontFeatureSettings = "tnum"),
            autoSize = TextAutoSize.StepBased(14.sp, 34.sp))
        Box(Modifier.size(48.dp).clearAndSetSemantics {
            if (compact) contentDescription = remaining
        }, Alignment.Center) {
            Canvas(Modifier.size(36.dp)) {
                val stroke = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(color.copy(alpha = .15f), style = stroke)
                drawArc(color, -90f, 360f * left / otp.period, false, style = stroke)
            }
            if (compact) Text(left.toString(), color = color, style = timerStyle, maxLines = 1,
                autoSize = TextAutoSize.StepBased(12.sp, 13.sp))
        }
    }
    if (!compact) Text(remaining, color = color, style = timerStyle)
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
