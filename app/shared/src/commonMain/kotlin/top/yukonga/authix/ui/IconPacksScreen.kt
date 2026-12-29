package top.yukonga.authix.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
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
import top.yukonga.authix.resources.*
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ArrowDown
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.SymbolCategory
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

// Mirrors MiuixIcons.Symbol.DeleteFill (not yet in published 0.9.5-rc06).
private val DeleteFillSymbol by lazy {
    VariableSymbol(
        name = "DeleteFill",
        category = SymbolCategory.Layout,
        encodedData = ":{BT=.-EG@Yt.6>l)5#Y#lUIeqlkjr~!{o#!h7XuSgW95h&~?!npl~4SGJ(,+=nb._=_p!?#.%Rg>#:./!bI7?kQB?8];'w6XTpR%PT65tRg#!Y9Rg&~2!R{Aj)!~*Rg/!|DJ)/#r[56m#jD!#6{Sg8U8Vt]:%YbWGMj*>d#5?9Q#!J<#P#!.PC!XG4uW'0!+3#P%(2Z0,v(a#`-G.CSyKx!L(w:iD3,^UKS['S9y'>?!!%!<&Rg-(f=|/?%pRd;J0Gx%P,!Ds#!4?xGC!h6o.#!+!OMWk8%>]=+^#C;m10Vqm^UyPPXgd_gM#oJ_RA.mP'W<[1~f!R#;K'WeU5Qh0fGs98%IK6*%)I1B<pJ]Sv?`UfS5fzrt2qj_kzMIKWWM#fQe0f6dg'BC~_~N8uJj'vk`E}*bf2w2EX1a=xBrWB,]c4HL>]JG%`BxxDV/iVFJ*611Q1,TmcV]XHi,1Pm(#e![Gr9p%v[-(;W_F_.iGj9:'l9>%LT#0z3kJ/Rt%n9d!&=z)WZZxZRo7Gp{j[E|bvVbqCG/#|<ClwF<VzWbn!//#_!Y%h7}o,;K5J]y**L8u.8or<!o7Gp,lCMYhu)Y[_RC52:>U9MChj*6p0#T2|r&~*!J8v^o1fmlS'(0]IQ+~mg|#J8_R.8zr9#I.'WH#=[y#N1LPR&E5eP^U'P5Qg0e6ah?::yJT>*9%z4!7'k3?&Pi*~rhht%^1*>F<-/s)sYRs9-:p/hc(r[>%`+i#,1",
    )
}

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
            verticalArrangement = Arrangement.spacedBy(12.dp),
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
                        Card(Modifier.fillMaxWidth()) {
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
                                    DeleteFillSymbol,
                                    stringResource(Res.string.icon_pack_remove_action, pack.metadata.name),
                                    Modifier.size(20.dp),
                                    tint = colors.onSurfaceVariantActions,
                                )
                            }
                        }
                    }
                }
            }
            ErrorBanner(state.error) { state.error = null }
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
