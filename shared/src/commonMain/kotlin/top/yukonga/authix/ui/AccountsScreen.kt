package top.yukonga.authix.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.ui.transfer.ResumeFile
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.authix.otp.Otp
import top.yukonga.authix.otp.codeAt
import top.yukonga.authix.otp.remainingSeconds
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.time.Clock

@Composable
internal fun AccountsScreen(state: AuthixState, transfers: TransferHost) {
    var adding by remember { mutableStateOf(false) }
    val search = remember { TextFieldState() }
    var searching by remember { mutableStateOf(false) }
    var group by remember { mutableStateOf<String?>(null) }
    val accounts = state.accounts
    val groups = remember(accounts) { accounts.map { it.group }.distinct().filter { it.isNotEmpty() } }
    val query = if (searching) search.text.toString().trim() else ""
    val shown = remember(accounts, query, group) { accounts.filter { it.matches(query, group) } }
    Scaffold(
        topBar = {
            TopAppBar("验证器", actions = {
                if (accounts.isNotEmpty()) Tool(MiuixIcons.Symbol.Search, if (searching) "关闭搜索" else "搜索") { searching = !searching }
                if (accounts.size > 1) Tool(MiuixIcons.Symbol.Sort1, "账户排序") { state.go(Page.REORDER) }
                Tool(MiuixIcons.Symbol.Settings, "设置") { state.go(Page.SETTINGS) }
            })
        },
        floatingActionButton = {
            FloatingActionButton({ if (!state.busy) adding = true }) {
                Symbol(MiuixIcons.Symbol.Add, "添加账户", Modifier.size(26.dp), tint = MiuixTheme.colorScheme.onPrimary)
            }
        },
    ) { padding ->
        OverlayBottomSheet(show = adding, title = "添加账户", onDismissRequest = { adding = false }) {
            Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState())) {
                ArrowPreference("扫描二维码", summary = "支持 Google Authenticator 批量迁入", onClick = {
                    adding = false
                    transfers.requestCamera()
                })
                ArrowPreference("从图片识别", onClick = { adding = false; transfers.chooseImage() })
                ArrowPreference("手动输入", onClick = { adding = false; state.edit(null) })
                ArrowPreference("导入备份", enabled = state.progress == null, onClick = { adding = false; transfers.openBackup() })
            }
        }
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(), Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 660.dp).fillMaxSize().padding(horizontal = 16.dp)) {
                if (searching) {
                    TextField(search, Modifier.fillMaxWidth().padding(bottom = 12.dp), label = "搜索服务或账户",
                        lineLimits = TextFieldLineLimits.SingleLine)
                }
                if (groups.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Choice("全部", group == null) { group = null }
                        for (item in groups) Choice(item, group == item) { group = item }
                    }
                }
                if (state.fileWaiting) ResumeFile(state)
                state.progress?.let { batch ->
                    Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                        Text("Google Authenticator · ${batch.received}/${batch.total}", fontWeight = FontWeight.Medium)
                        Hint("继续添加同一批次的二维码。全部收齐后才可导入，锁定会清除本次进度。")
                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Choice("扫码", true, transfers::requestCamera)
                            Choice("选图片", false, transfers::chooseImage)
                            Choice("取消迁移", false, state::cancelBatch)
                        }
                    }
                }
                ErrorText(state.error)
                when {
                    accounts.isEmpty() -> Column(
                        Modifier.fillMaxSize().padding(bottom = 72.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                    ) {
                        Box(Modifier.size(84.dp).background(MiuixTheme.colorScheme.primary.copy(alpha = .1f), CircleShape), Alignment.Center) {
                            Symbol(MiuixIcons.Symbol.Key, null, Modifier.size(42.dp), tint = MiuixTheme.colorScheme.primary)
                        }
                        Text("还没有账户", fontWeight = FontWeight.Medium, fontSize = 20.sp)
                        Hint("点右下角的加号，添加第一个验证码。")
                    }
                    shown.isEmpty() -> {
                        Hint("没有匹配的账户")
                        TextButton("清除筛选", { searching = false; group = null; search.edit { replace(0, length, "") } })
                    }
                    else -> CodeList(shown, state::copy, state::edit)
                }
            }
        }
    }
}

@Composable
private fun CodeList(accounts: List<Account>, copy: (Account) -> Unit, edit: (String) -> Unit) {
    val tick = produceState(Clock.System.now().toEpochMilliseconds()) {
        while (true) {
            val now = Clock.System.now().toEpochMilliseconds()
            value = now
            delay(1000 - now.mod(1000L))
        }
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(top = 4.dp, bottom = 108.dp)) {
        items(accounts, key = { it.id }) { account ->
            val otp = account.otp
            Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                onClick = { copy(account) }, onLongPress = { edit(account.id) }, showIndication = true) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(otp.issuer.ifEmpty { otp.name }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (otp.issuer.isNotEmpty()) Text(otp.name, style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Tool(MiuixIcons.Symbol.More, "管理账户") { edit(account.id) }
                }
                CodeLine(otp, tick.value)
            }
        }
    }
}

@Composable
private fun CodeLine(otp: Otp, now: Long) {
    val window = now / 1000 / otp.period
    var code by remember(otp, window) { mutableStateOf("") }
    LaunchedEffect(otp, window) {
        code = withContext(Dispatchers.Default) { otp.codeAt(now) }.chunked(otp.digits / 2).joinToString(" ")
    }
    val left = otp.remainingSeconds(now)
    val color = if (left <= 5) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.primary
    val compact = otp.period <= 99
    val timerStyle = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum")
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(code, Modifier.weight(1f), color = color, maxLines = 1, letterSpacing = 1.8.sp,
            fontWeight = FontWeight.SemiBold, style = MiuixTheme.textStyles.title1.copy(fontFeatureSettings = "tnum"),
            autoSize = TextAutoSize.StepBased(14.sp, 34.sp))
        Box(Modifier.size(48.dp).clearAndSetSemantics {
            if (compact) contentDescription = "剩余 $left 秒"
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
    if (!compact) Text(remainingLabel(left), color = color, style = timerStyle)
}

internal fun remainingLabel(seconds: Int): String = buildString {
    append("剩余 ")
    if (seconds >= 86400) append("${seconds / 86400} 天 ")
    if (seconds >= 3600) append("${seconds / 3600 % 24} 小时 ")
    if (seconds >= 60) append("${seconds / 60 % 60} 分 ")
    append("${seconds % 60} 秒")
}
