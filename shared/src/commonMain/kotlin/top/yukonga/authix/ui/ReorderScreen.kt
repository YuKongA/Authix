package top.yukonga.authix.ui

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import androidx.compose.ui.draw.rotate
import top.yukonga.miuix.kmp.icon.symbol.ArrowDown
import top.yukonga.miuix.kmp.icon.symbol.Menu
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ReorderScreen(state: AuthixState) {
    val order = state.order
    val enabled = !state.busy
    val list = rememberLazyListState()
    var dragging by remember { mutableStateOf<String?>(null) }
    val bar = MiuixScrollBehavior()
    GlassPage("账户排序", list.canScrollBackward, onBack = state::back, scroll = bar) { padding ->
        Column(Modifier.widthIn(max = 600.dp).fillMaxSize().padding(horizontal = 16.dp)
            .padding(bottom = padding.calculateBottomPadding() + 16.dp)) {
            LazyColumn(Modifier.weight(1f).pageScroll(bar), list, overscrollEffect = null,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(top = padding.calculateTopPadding() + 16.dp, bottom = 16.dp)) {
                item { Hint("拖动手柄或点上下箭头调整顺序。") }
                itemsIndexed(order, key = { _, account -> account.id }) { index, account ->
                    val id = account.id
                    Card(Modifier.fillMaxWidth().semantics {
                        customActions = buildList {
                            if (enabled && index > 0) add(CustomAccessibilityAction("上移") { state.moveAccount(id, index - 1) })
                            if (enabled && index < order.lastIndex) add(CustomAccessibilityAction("下移") { state.moveAccount(id, index + 1) })
                        }
                    }) {
                        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(listOf(account.otp.issuer, account.otp.name).filter(String::isNotEmpty).joinToString(" · "),
                                Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (index > 0) {
                                IconButton({ state.moveAccount(id, index - 1) }, Modifier.size(48.dp), enabled = enabled) {
                                    Symbol(MiuixIcons.Symbol.ArrowDown, "上移", Modifier.size(20.dp).rotate(180f), tint = MiuixTheme.colorScheme.onSurface)
                                }
                            }
                            if (index < order.lastIndex) {
                                IconButton({ state.moveAccount(id, index + 1) }, Modifier.size(48.dp), enabled = enabled) {
                                    Symbol(MiuixIcons.Symbol.ArrowDown, "下移", Modifier.size(20.dp), tint = MiuixTheme.colorScheme.onSurface)
                                }
                            }
                            Box(Modifier.size(48.dp).pointerInput(id, enabled) {
                                if (!enabled) return@pointerInput
                                var y = 0f
                                detectDragGestures(
                                    onDragStart = { down ->
                                        val row = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }
                                        y = (row?.offset ?: 0) + down.y
                                        dragging = id
                                    },
                                    onDragCancel = { dragging = null },
                                    onDragEnd = { dragging = null },
                                ) { change, delta ->
                                    change.consume()
                                    y += delta.y
                                    val rows = list.layoutInfo.visibleItemsInfo
                                    val target = rows.firstOrNull { y >= it.offset && y < it.offset + it.size }?.key
                                    if (target != null && target != id) {
                                        state.moveAccount(id, state.order.indexOfFirst { it.id == target })
                                    }
                                }
                            }, Alignment.Center) {
                                Symbol(MiuixIcons.Symbol.Menu, if (enabled) "拖动排序" else null, Modifier.size(22.dp),
                                    tint = if (enabled && dragging == id) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
            }
            ErrorText(state.error)
            Primary("保存顺序", state.busy) { state.update(order) }
        }
    }
}
