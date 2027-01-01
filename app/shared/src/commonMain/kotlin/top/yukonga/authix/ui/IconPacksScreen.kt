package top.yukonga.authix.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.resources.Res
import top.yukonga.authix.resources.icon_pack_item
import top.yukonga.authix.resources.icon_pack_move_down
import top.yukonga.authix.resources.icon_pack_move_up
import top.yukonga.authix.resources.icon_pack_priority_item
import top.yukonga.authix.resources.icon_pack_remove_action
import top.yukonga.authix.resources.icon_packs
import top.yukonga.authix.resources.icon_packs_empty
import top.yukonga.authix.resources.icon_packs_empty_hint
import top.yukonga.authix.resources.icon_packs_hint
import top.yukonga.authix.resources.import_icon_pack
import top.yukonga.authix.resources.working
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ArrowDown
import top.yukonga.miuix.kmp.icon.symbol.DeleteFill
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun IconPacksScreen(state: AuthixState, host: TransferHost) {
    val active = state.page == Page.ICON_PACKS
    val packs = state.iconPacks
    val list = rememberLazyListState()
    val bar = MiuixScrollBehavior()
    var showWorking by remember { mutableStateOf(false) }
    LaunchedEffect(state.busy) {
        if (state.busy) {
            delay(150)
            showWorking = true
        } else {
            showWorking = false
        }
    }

    GlassPage(
        title = stringResource(Res.string.icon_packs),
        scrolled = list.canScrollBackward,
        onBack = state::back,
        scroll = bar,
    ) { padding ->
        Column(
            Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .padding(bottom = padding.calculateBottomPadding())
                .consumeWindowInsets(padding)
                .padding(horizontal = 12.dp)
                .padding(bottom = 12.dp),
        ) {
            LazyColumn(
                Modifier.weight(1f).pageScroll(bar),
                state = list,
                overscrollEffect = null,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(top = padding.calculateTopPadding() + 12.dp, bottom = 4.dp),
            ) {
                item(key = "icon-packs-hint") {
                    NoticeCard(NoticeTone.INFO, body = stringResource(Res.string.icon_packs_hint))
                }
                if (packs.isEmpty()) {
                    item(key = "icon-packs-empty") {
                        Card(Modifier.fillMaxWidth().animateItem()) {
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    stringResource(Res.string.icon_packs_empty),
                                    style = MiuixTheme.textStyles.body1,
                                    fontWeight = FontWeight.Medium,
                                )
                                Hint(stringResource(Res.string.icon_packs_empty_hint))
                            }
                        }
                    }
                }
                itemsIndexed(packs, key = { _, pack -> pack.metadata.uuid }) { index, pack ->
                    val canEdit = !state.busy
                    val canMoveUp = canEdit && index > 0
                    val canMoveDown = canEdit && index < packs.lastIndex
                    val colors = MiuixTheme.colorScheme
                    Card(Modifier.fillMaxWidth().animateItem()) {
                        Row(
                            Modifier.padding(start = 16.dp, end = 4.dp).heightIn(min = 64.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                Modifier.weight(1f).padding(vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    pack.metadata.name,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (packs.size > 1) {
                                        stringResource(Res.string.icon_pack_priority_item, index + 1, pack.metadata.iconCount)
                                    } else {
                                        stringResource(Res.string.icon_pack_item, pack.metadata.iconCount)
                                    },
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = colors.onSurfaceVariantSummary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (packs.size > 1) {
                                PackMoveButton(
                                    label = stringResource(Res.string.icon_pack_move_up, pack.metadata.name),
                                    enabled = canMoveUp,
                                    rotation = 180f,
                                ) { if (active) state.moveIconPack(pack.metadata.uuid, -1) }
                                PackMoveButton(
                                    label = stringResource(Res.string.icon_pack_move_down, pack.metadata.name),
                                    enabled = canMoveDown,
                                    rotation = 0f,
                                ) { if (active) state.moveIconPack(pack.metadata.uuid, +1) }
                            }
                            IconButton(
                                onClick = { if (active) state.removeIconPack(pack.metadata.uuid) },
                                modifier = Modifier.size(48.dp),
                                enabled = canEdit,
                            ) {
                                Symbol(
                                    MiuixIcons.Symbol.DeleteFill,
                                    stringResource(Res.string.icon_pack_remove_action, pack.metadata.name),
                                    Modifier.size(20.dp),
                                    tint = colors.onSurfaceVariantActions,
                                )
                            }
                        }
                    }
                }
            }
            ErrorBanner(state.error, Modifier.padding(top = 12.dp)) { state.error = null }
            Spacer(Modifier.height(12.dp))
            TextButton(
                text = stringResource(if (showWorking) Res.string.working else Res.string.import_icon_pack),
                onClick = { if (active && !state.busy) host.openIconPack() },
                modifier = Modifier.fillMaxWidth(),
                enabled = !showWorking,
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}

@Composable
private fun PackMoveButton(label: String, enabled: Boolean, rotation: Float, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(48.dp), enabled = enabled) {
        val color = MiuixTheme.colorScheme.onSurface
        val tint by animateColorAsState(
            targetValue = if (enabled) color else color.copy(alpha = .25f),
            animationSpec = tween(durationMillis = 200),
            label = "packMoveTint",
        )
        Symbol(MiuixIcons.Symbol.ArrowDown, label, Modifier.size(20.dp).rotate(rotation), tint = tint)
    }
}
