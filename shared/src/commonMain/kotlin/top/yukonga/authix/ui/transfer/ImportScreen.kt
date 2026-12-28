package top.yukonga.authix.ui.transfer

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.authix.transfer.ImportPreview.Match
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.ui.*
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.preference.CheckboxPreference

@Composable
internal fun CameraScreen(state: AuthixState, host: TransferHost) {
    GlassPage("扫描二维码", scrolled = false, onBack = state::back) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).padding(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Box(Modifier.weight(1f).fillMaxWidth(), propagateMinConstraints = true) { host.Camera() }
            Hint("将二维码放在取景框中央。识别后可预览并确认，不会自动添加账户。")
        }
    }
}

@Composable
internal fun ImportScreen(state: AuthixState) {
    val preview = state.preview ?: return
    val keep = state.conflicts
    val added = preview.rows.count { it.match == Match.NEW } + keep.size
    val skipped = preview.rows.size - added
    val list = rememberLazyListState()
    val bar = MiuixScrollBehavior()
    val title = if (preview.freshRestore) "确认还原" else "确认导入"
    val cancel = if (preview.freshRestore) "取消还原" else "取消导入"
    GlassPage(title, list.canScrollBackward, onBack = state::back, backLabel = cancel, scroll = bar) { insets ->
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxSize()
                .padding(bottom = insets.calculateBottomPadding()).consumeWindowInsets(insets)
                .imePadding().padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LazyColumn(Modifier.weight(1f).pageScroll(bar), state = list, overscrollEffect = null,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(top = insets.calculateTopPadding() + 12.dp)) {
                item {
                    if (preview.freshRestore) {
                        Text("将还原 $added 个账户")
                        Hint("保留备份中的分组和顺序。下一步可选择本机的解锁方式。")
                    } else {
                        Text(preview.source)
                        Hint("新增 $added 个，跳过 $skipped 个，不支持 ${preview.rejected.size} 个。不会覆盖现有账户。")
                    }
                }
                items(preview.rows, key = { it.account.id }) { row ->
                    val otp = row.account.otp
                    val id = row.account.id
                    Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                        Text(listOf(otp.issuer, otp.name).filter { it.isNotEmpty() }.joinToString(" · "))
                        Hint("${otp.algorithm} · ${otp.digits} 位 · ${otp.period} 秒")
                        if (row.account.group.isNotEmpty()) Hint("分组：${row.account.group}")
                        when (row.match) {
                            Match.NEW -> Hint("新增")
                            Match.SAME -> Hint("已存在，跳过")
                            Match.CONFLICT -> CheckboxPreference(title = "账户冲突，保留两条", checked = id in keep,
                                enabled = !state.busy, onCheckedChange = { state.keepConflict(id, it) })
                        }
                    }
                }
                items(preview.rejected) { Hint(it) }
            }
            ErrorText(state.error)
            if (preview.freshRestore) Primary("下一步", state.busy, state::confirmImport)
            else if (added > 0) Primary("导入 $added 个账户", state.busy, state::confirmImport)
            else TextButton("取消导入", state::back, Modifier.fillMaxWidth())
        }
    }
}
