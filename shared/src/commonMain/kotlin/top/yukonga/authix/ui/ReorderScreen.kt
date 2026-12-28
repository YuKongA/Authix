package top.yukonga.authix.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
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
    val order = state.order
    val list = rememberLazyListState()
    val bar = MiuixScrollBehavior()
    val haptics = LocalHapticFeedback.current
    GlassPage(stringResource(Res.string.account_reorder), list.canScrollBackward, onBack = state::back, scroll = bar) { padding ->
        val reorder = rememberReorderableLazyListState(list) { from, to ->
            // The first list item is the instruction, not an account.
            if (state.moveAccount(from.key as String, to.index - 1)) {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            }
        }
        val canEdit = !state.busy && !reorder.isAnyItemDragging
        // Edge scrolling bypasses nested scroll. Keep its viewport below the visible title.
        Column(Modifier.widthIn(max = 600.dp).fillMaxSize().padding(horizontal = 16.dp)
            .padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LazyColumn(Modifier.weight(1f).pageScroll(bar), list, overscrollEffect = null,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 8.dp)) {
                item {
                    Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Hint(stringResource(Res.string.account_reorder_hint))
                    }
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
                        Card(Modifier.fillMaxWidth(), colors = CardDefaults.defaultColors(
                            color = if (dragging) lerp(colors.surfaceContainer, colors.primary, .14f) else colors.surfaceContainer,
                        )) {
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
                                        tint = if (dragging) colors.primary else colors.onSurfaceVariantSummary)
                                }
                            }
                        }
                    }
                }
            }
            ErrorText(state.error)
            TextButton(stringResource(if (state.busy) Res.string.working else Res.string.account_save_order),
                { state.update(order) }, Modifier.fillMaxWidth(), enabled = canEdit && order != state.accounts,
                colors = ButtonDefaults.textButtonColorsPrimary())
        }
    }
}

@Composable
private fun MoveButton(label: String, enabled: Boolean, rotation: Float, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(48.dp), enabled = enabled) {
        val color = MiuixTheme.colorScheme.onSurface
        Symbol(MiuixIcons.Symbol.ArrowDown, label, Modifier.size(20.dp).rotate(rotation),
            tint = if (enabled) color else color.copy(alpha = .25f))
    }
}
