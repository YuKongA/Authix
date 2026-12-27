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
import top.yukonga.authix.accounts.move
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Menu
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ReorderScreen(state: AuthixState) {
    var order by remember { mutableStateOf(state.accounts) }
    val list = rememberLazyListState()
    var dragging by remember { mutableStateOf<String?>(null) }
    Scaffold(topBar = { TopAppBar("账户排序", expandable = false, navigationIcon = {
        Tool(MiuixIcons.Symbol.Back, "返回", state::back)
    }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Hint("拖动右侧手柄调整顺序。")
            LazyColumn(Modifier.widthIn(max = 600.dp).weight(1f), list,
                verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 16.dp)) {
                itemsIndexed(order, key = { _, account -> account.id }) { index, account ->
                    val id = account.id
                    Card(Modifier.fillMaxWidth().semantics {
                        customActions = buildList {
                            if (index > 0) add(CustomAccessibilityAction("上移") { order = order.move(index, index - 1); true })
                            if (index < order.lastIndex) add(CustomAccessibilityAction("下移") { order = order.move(index, index + 1); true })
                        }
                    }) {
                        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(listOf(account.otp.issuer, account.otp.name).filter(String::isNotEmpty).joinToString(" · "),
                                Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Box(Modifier.size(60.dp).pointerInput(id) {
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
                                    val to = rows.firstOrNull { y >= it.offset && y < it.offset + it.size }?.index
                                    val from = order.indexOf(account)
                                    if (to != null && to != from) order = order.move(from, to)
                                }
                            }, Alignment.Center) {
                                Symbol(MiuixIcons.Symbol.Menu, "拖动排序", Modifier.size(22.dp),
                                    tint = if (dragging == id) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface)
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
