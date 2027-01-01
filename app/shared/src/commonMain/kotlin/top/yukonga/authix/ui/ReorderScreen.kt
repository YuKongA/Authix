package top.yukonga.authix.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.resources.Res
import top.yukonga.authix.resources.account_drag
import top.yukonga.authix.resources.account_move_down
import top.yukonga.authix.resources.account_move_up
import top.yukonga.authix.resources.account_reorder
import top.yukonga.authix.resources.account_reorder_hint
import top.yukonga.authix.resources.account_save_order
import top.yukonga.authix.resources.account_service_and_name
import top.yukonga.authix.resources.group_name
import top.yukonga.authix.resources.working
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ArrowDown
import top.yukonga.miuix.kmp.icon.symbol.Menu
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs

@Stable
private class DragReorderState(
    private val listState: LazyListState,
    private val scope: CoroutineScope,
    private val headerCount: Int,
    private val onMove: (id: String, toIndex: Int) -> Boolean,
    private val onSwapped: () -> Unit,
) {
    var draggedKey by mutableStateOf<String?>(null)
        private set
    var draggedTopPx by mutableFloatStateOf(0f)
        private set
    var settlingKey by mutableStateOf<String?>(null)
        private set
    var settlingOffset by mutableStateOf(Animatable(0f))
        private set
    private var settleJob: Job? = null
    private var startItemOffsetPx = 0f
    private var startPointerRootY = 0f
    private var lastKnownItemOffset = 0
    private var pendingIndex: Int? = null
    val isDragging: Boolean get() = draggedKey != null

    fun start(key: String, pointerRootY: Float): Boolean {
        val current = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return false
        val carryOffset = if (settlingKey == key) settlingOffset.value else 0f
        settleJob?.cancel()
        settlingKey = null
        draggedKey = key
        startItemOffsetPx = current.offset.toFloat() + carryOffset
        startPointerRootY = pointerRootY
        draggedTopPx = startItemOffsetPx
        lastKnownItemOffset = current.offset
        pendingIndex = null
        return true
    }

    fun updatePointer(pointerRootY: Float) {
        val key = draggedKey ?: return
        draggedTopPx = startItemOffsetPx + (pointerRootY - startPointerRootY)
        checkSwaps(key)
    }

    fun currentTranslationY(key: String): Float {
        val current = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
        if (current != null) lastKnownItemOffset = current.offset
        return draggedTopPx - lastKnownItemOffset
    }

    fun end() {
        val key = draggedKey ?: return
        val remaining = currentTranslationY(key)
        draggedKey = null
        draggedTopPx = 0f
        pendingIndex = null
        if (abs(remaining) > 0.5f) {
            settleJob?.cancel()
            val anim = Animatable(remaining)
            settlingOffset = anim
            settlingKey = key
            settleJob = scope.launch {
                anim.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )
                if (settlingKey == key) settlingKey = null
            }
        } else {
            settleJob?.cancel()
            settlingKey = null
        }
    }

    fun cancel() {
        settleJob?.cancel()
        settlingKey = null
        draggedKey = null
        draggedTopPx = 0f
        pendingIndex = null
    }

    fun checkSwaps(key: String) {
        val visible = listState.layoutInfo.visibleItemsInfo
        val current = visible.firstOrNull { it.key == key } ?: return
        lastKnownItemOffset = current.offset
        val expected = pendingIndex
        if (expected != null) {
            // Wait until Compose commits the previous swap to layoutInfo to avoid stale-index ping-pong.
            if (current.index != expected) return
            pendingIndex = null
        }

        val currentCenter = draggedTopPx + current.size / 2f
        val offsetFromSlot = draggedTopPx - current.offset
        val neighbor = when {
            offsetFromSlot > 0f -> visible.firstOrNull { it.index == current.index + 1 }
                ?.takeIf { currentCenter > it.offset + it.size / 2f }

            offsetFromSlot < 0f -> visible.firstOrNull { it.index == current.index - 1 && it.index >= headerCount }
                ?.takeIf { currentCenter < it.offset + it.size / 2f }

            else -> null
        } ?: return

        val firstIndex = listState.firstVisibleItemIndex
        val firstOffset = listState.firstVisibleItemScrollOffset
        val targetAccountIndex = neighbor.index - headerCount
        if (onMove(key, targetAccountIndex)) {
            // Keep LazyColumn anchored in place instead of jumping to follow the moved firstVisibleItem key.
            if (firstIndex == current.index || firstIndex == neighbor.index) {
                listState.requestScrollToItem(firstIndex, firstOffset)
            }
            pendingIndex = neighbor.index
            onSwapped()
        }
    }
}

@Composable
internal fun ReorderScreen(state: AuthixState) {
    val active = state.page == Page.REORDER
    // Keep the last visible list and button state stable while the page animates out on pop.
    val snapshot = remember {
        object {
            var order = state.order
            var canSave = false
            var canEdit = true
        }
    }
    val order = if (active) state.order.also { snapshot.order = it } else snapshot.order
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val currentState by rememberUpdatedState(state)
    val reorder = remember(list, scope) {
        DragReorderState(
            listState = list,
            scope = scope,
            headerCount = 1,
            onMove = { id, to -> currentState.moveAccount(id, to) },
            onSwapped = { haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick) },
        )
    }
    val bar = MiuixScrollBehavior(canScroll = { !reorder.isDragging })
    val safeTop = safeInsets().asPaddingValues().calculateTopPadding()
    val density = LocalDensity.current
    val topEdgeOffsetPx = with(density) { (safeTop + TopAppBarDefaults.CollapsedHeight).toPx() }
    val autoScrollZonePx = with(density) { 72.dp.toPx() }
    val maxAutoScrollPerSecondPx = with(density) { 640.dp.toPx() }

    LaunchedEffect(active) {
        if (!active) reorder.cancel()
    }

    // Smooth edge auto-scrolling while holding a dragged card near the top or bottom edge.
    LaunchedEffect(reorder.draggedKey) {
        val key = reorder.draggedKey ?: return@LaunchedEffect
        var lastFrameNanos = 0L
        while (reorder.draggedKey == key) {
            val deltaSeconds = withFrameNanos { frameNanos ->
                val elapsed = if (lastFrameNanos == 0L) 0f else (frameNanos - lastFrameNanos) / 1_000_000_000f
                lastFrameNanos = frameNanos
                elapsed.coerceIn(0f, 0.05f)
            }
            if (deltaSeconds <= 0f) continue
            val layout = list.layoutInfo
            val current = layout.visibleItemsInfo.firstOrNull { it.key == key } ?: continue
            val top = reorder.draggedTopPx
            val bottom = top + current.size
            val topTrigger = layout.viewportStartOffset + topEdgeOffsetPx + autoScrollZonePx
            val bottomTrigger = layout.viewportEndOffset - autoScrollZonePx
            val scrollDelta = when {
                top < topTrigger && list.canScrollBackward -> {
                    val ratio = ((topTrigger - top) / autoScrollZonePx).coerceIn(0f, 1f)
                    -maxAutoScrollPerSecondPx * ratio * deltaSeconds
                }

                bottom > bottomTrigger && list.canScrollForward -> {
                    val ratio = ((bottom - bottomTrigger) / autoScrollZonePx).coerceIn(0f, 1f)
                    maxAutoScrollPerSecondPx * ratio * deltaSeconds
                }

                else -> 0f
            }
            if (scrollDelta != 0f) {
                val consumed = list.scrollBy(scrollDelta)
                if (consumed != 0f) reorder.checkSwaps(key)
            }
        }
    }

    GlassPage(stringResource(Res.string.account_reorder), list.canScrollBackward, onBack = state::back, scroll = bar) { padding ->
        val canEdit = if (active) {
            (!state.busy && !reorder.isDragging).also { snapshot.canEdit = it }
        } else {
            snapshot.canEdit
        }
        val canSave = if (active) {
            (canEdit && order.isNotEmpty() && order != state.accounts).also { snapshot.canSave = it }
        } else {
            snapshot.canSave
        }
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxSize()
                .padding(bottom = padding.calculateBottomPadding()).consumeWindowInsets(padding)
                .padding(horizontal = 12.dp).padding(bottom = 12.dp),
        ) {
            LazyColumn(
                Modifier.weight(1f).pageScroll(bar),
                list,
                userScrollEnabled = !reorder.isDragging,
                overscrollEffect = null,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(top = padding.calculateTopPadding() + 12.dp, bottom = 4.dp),
            ) {
                item(key = "reorder-hint") {
                    NoticeCard(NoticeTone.INFO, body = stringResource(Res.string.account_reorder_hint))
                }
                itemsIndexed(order, key = { _, account -> account.id }) { index, account ->
                    val id = account.id
                    val otp = account.otp
                    val label = if (otp.issuer.isEmpty()) otp.name else stringResource(Res.string.account_service_and_name, otp.issuer, otp.name)
                    val up = stringResource(Res.string.account_move_up, label)
                    val down = stringResource(Res.string.account_move_down, label)
                    val canMoveUp = canEdit && index > 0
                    val canMoveDown = canEdit && index < order.lastIndex
                    val dragging = reorder.draggedKey == id
                    val settling = !dragging && reorder.settlingKey == id
                    val colors = MiuixTheme.colorScheme
                    val cardColor by animateColorAsState(
                        targetValue = if (dragging) lerp(colors.surfaceContainer, colors.primary, .14f) else colors.surfaceContainer,
                        animationSpec = tween(durationMillis = 200),
                        label = "reorderCardColor",
                    )
                    val handleTint by animateColorAsState(
                        targetValue = if (dragging) colors.primary else colors.onSurfaceVariantSummary,
                        animationSpec = tween(durationMillis = 200),
                        label = "reorderHandleTint",
                    )
                    val canDrag by rememberUpdatedState(active && !state.busy)
                    var handleCoords by remember(id) { mutableStateOf<LayoutCoordinates?>(null) }
                    val itemModifier = when {
                        dragging ->
                            Modifier
                                .fillMaxWidth()
                                .zIndex(1f)
                                .graphicsLayer { translationY = reorder.currentTranslationY(id) }

                        settling ->
                            Modifier
                                .fillMaxWidth()
                                .zIndex(1f)
                                .graphicsLayer { translationY = reorder.settlingOffset.value }

                        else ->
                            Modifier
                                .fillMaxWidth()
                                .animateItem()
                    }
                    Card(itemModifier, colors = CardDefaults.defaultColors(color = cardColor)) {
                        Row(Modifier.padding(start = 16.dp, end = 4.dp).heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (state.showIcons) {
                                AccountIcon(otp, state.iconPacks, modifier = Modifier.padding(end = 12.dp), size = 36.dp)
                            }
                            Column(
                                Modifier.weight(1f).padding(vertical = 10.dp).semantics(mergeDescendants = true) {
                                    customActions = buildList {
                                        if (canMoveUp) add(CustomAccessibilityAction(up) { state.moveAccount(id, index - 1) })
                                        if (canMoveDown) add(CustomAccessibilityAction(down) { state.moveAccount(id, index + 1) })
                                    }
                                },
                            ) {
                                Text(otp.issuer.ifEmpty { otp.name }, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (otp.issuer.isNotEmpty()) {
                                    Text(
                                        otp.name,
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = colors.onSurfaceVariantSummary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (account.group.isNotEmpty()) {
                                    Text(
                                        stringResource(Res.string.group_name, account.group),
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = colors.onSurfaceVariantSummary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            MoveButton(up, canMoveUp, 180f) { state.moveAccount(id, index - 1) }
                            MoveButton(down, canMoveDown, 0f) { state.moveAccount(id, index + 1) }
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .onGloballyPositioned { handleCoords = it }
                                    .pointerInput(id) {
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            if (!canDrag) return@awaitEachGesture
                                            val coords = handleCoords?.takeIf { it.isAttached } ?: return@awaitEachGesture
                                            // Claim the gesture on down before LazyColumn/topBar touch-slop starts.
                                            down.consume()
                                            if (!reorder.start(id, coords.localToRoot(down.position).y)) return@awaitEachGesture
                                            haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                            try {
                                                while (true) {
                                                    val event = awaitPointerEvent()
                                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                    if (!change.pressed) {
                                                        change.consume()
                                                        break
                                                    }
                                                    change.consume()
                                                    val liveCoords = handleCoords?.takeIf { it.isAttached } ?: continue
                                                    reorder.updatePointer(liveCoords.localToRoot(change.position).y)
                                                }
                                            } finally {
                                                if (reorder.draggedKey == id) {
                                                    reorder.end()
                                                    haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                                                }
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Symbol(
                                    MiuixIcons.Symbol.Menu,
                                    stringResource(Res.string.account_drag, label),
                                    Modifier.size(22.dp),
                                    tint = handleTint,
                                )
                            }
                        }
                    }
                }
            }
            ErrorBanner(state.error, Modifier.padding(top = 12.dp))
            Spacer(Modifier.height(12.dp))
            TextButton(
                stringResource(if (state.busy) Res.string.working else Res.string.account_save_order),
                { if (active && canSave) state.update(order) },
                Modifier.fillMaxWidth(),
                enabled = canSave,
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}

@Composable
private fun MoveButton(label: String, enabled: Boolean, rotation: Float, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(48.dp), enabled = enabled) {
        val color = MiuixTheme.colorScheme.onSurface
        val tint by animateColorAsState(
            targetValue = if (enabled) color else color.copy(alpha = .25f),
            animationSpec = tween(durationMillis = 200),
            label = "reorderMoveTint",
        )
        Symbol(MiuixIcons.Symbol.ArrowDown, label, Modifier.size(20.dp).rotate(rotation), tint = tint)
    }
}
