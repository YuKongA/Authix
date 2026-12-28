package top.yukonga.authix.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import top.yukonga.authix.resources.*
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ArrowDown
import top.yukonga.miuix.kmp.icon.symbol.Menu
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
    var isDragging by remember { mutableStateOf(false) }
    val bar = MiuixScrollBehavior(canScroll = { !isDragging })
    val haptics = LocalHapticFeedback.current
    val safeTop = safeInsets().asPaddingValues().calculateTopPadding()
    val scrollThresholdPadding = remember(safeTop) { PaddingValues(top = safeTop + TopAppBarDefaults.CollapsedHeight) }
    GlassPage(stringResource(Res.string.account_reorder), list.canScrollBackward, onBack = state::back, scroll = bar) { padding ->
        val reorder = rememberReorderableLazyListState(list, scrollThresholdPadding = scrollThresholdPadding) { from, to ->
            // The first list item is the instruction, not an account.
            if (state.moveAccount(from.key as String, to.index - 1)) {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            }
        }
        SideEffect { isDragging = reorder.isAnyItemDragging }
        val canEdit = if (active) {
            (!state.busy && !reorder.isAnyItemDragging).also { snapshot.canEdit = it }
        } else snapshot.canEdit
        val canSave = if (active) {
            (canEdit && order.isNotEmpty() && order != state.accounts).also { snapshot.canSave = it }
        } else snapshot.canSave
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxSize()
                .padding(bottom = padding.calculateBottomPadding()).consumeWindowInsets(padding)
                .padding(horizontal = 12.dp).padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LazyColumn(
                Modifier.weight(1f).pageScroll(bar),
                list,
                overscrollEffect = null,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(top = padding.calculateTopPadding() + 12.dp, bottom = 4.dp),
            ) {
                item {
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
                    ReorderableItem(reorder, key = id, enabled = !state.busy) { dragging ->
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
                        Card(Modifier.fillMaxWidth(), colors = CardDefaults.defaultColors(color = cardColor)) {
                            Row(Modifier.padding(start = 16.dp, end = 4.dp).heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).padding(vertical = 10.dp).semantics(mergeDescendants = true) {
                                    customActions = buildList {
                                        if (canMoveUp) add(CustomAccessibilityAction(up) { state.moveAccount(id, index - 1) })
                                        if (canMoveDown) add(CustomAccessibilityAction(down) { state.moveAccount(id, index + 1) })
                                    }
                                }) {
                                    Text(otp.issuer.ifEmpty { otp.name }, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (otp.issuer.isNotEmpty()) Text(otp.name, style = MiuixTheme.textStyles.footnote1,
                                        color = colors.onSurfaceVariantSummary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (account.group.isNotEmpty()) Text(stringResource(Res.string.group_name, account.group),
                                        style = MiuixTheme.textStyles.footnote1, color = colors.onSurfaceVariantSummary,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                MoveButton(up, canMoveUp, 180f) { state.moveAccount(id, index - 1) }
                                MoveButton(down, canMoveDown, 0f) { state.moveAccount(id, index + 1) }
                                Box(Modifier.size(48.dp).draggableHandle(
                                    enabled = !state.busy,
                                    onDragStarted = { haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate) },
                                    onDragStopped = { haptics.performHapticFeedback(HapticFeedbackType.GestureEnd) },
                                ), Alignment.Center) {
                                    Symbol(MiuixIcons.Symbol.Menu, stringResource(Res.string.account_drag, label), Modifier.size(22.dp),
                                        tint = handleTint)
                                }
                            }
                        }
                    }
                }
            }
            ErrorBanner(state.error)
            TextButton(stringResource(if (state.busy) Res.string.working else Res.string.account_save_order),
                { if (active && canSave) state.update(order) }, Modifier.fillMaxWidth(), enabled = canSave,
                colors = ButtonDefaults.textButtonColorsPrimary())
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
