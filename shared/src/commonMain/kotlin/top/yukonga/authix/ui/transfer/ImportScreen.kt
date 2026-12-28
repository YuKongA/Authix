package top.yukonga.authix.ui.transfer

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.resources.*
import top.yukonga.authix.transfer.ImportPreview.Match
import top.yukonga.authix.transfer.ImportPreview.Source
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.ui.*
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.preference.CheckboxPreference

@Composable
internal fun CameraScreen(state: AuthixState, host: TransferHost) {
    GlassPage(stringResource(Res.string.scan_qr), scrolled = false, onBack = state::back) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).padding(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Box(Modifier.weight(1f).fillMaxWidth(), propagateMinConstraints = true) { host.Camera() }
            Hint(stringResource(Res.string.transfer_scan_hint))
        }
    }
}

@Composable
internal fun ImportScreen(state: AuthixState) {
    val preview = state.preview ?: return
    val keep = state.conflicts
    val added = preview.rows.count { it.match == Match.NEW } + keep.size
    val skipped = preview.rows.size - added + preview.skippedWithoutOtp
    val rejected = preview.rejected.size + preview.fileIssues.size
    val list = rememberLazyListState()
    val bar = MiuixScrollBehavior()
    val title = stringResource(if (preview.freshRestore) Res.string.transfer_review_restore else Res.string.transfer_review_import)
    val cancel = stringResource(if (preview.freshRestore) Res.string.transfer_cancel_restore else Res.string.transfer_cancel_import)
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
                    if (preview.freshRestore && preview.source == Source.BACKUP) {
                        Text(pluralStringResource(Res.plurals.transfer_restore_count, added, added))
                        Hint(stringResource(Res.string.transfer_restore_groups))
                    } else {
                        Text(stringResource(preview.source.labelResource))
                        Hint(stringResource(Res.string.transfer_import_summary, added, skipped, rejected))
                    }
                    if (preview.source == Source.JSON || preview.source == Source.CSV || preview.source == Source.TXT) {
                        if (preview.skippedWithoutOtp > 0) Hint(stringResource(Res.string.account_file_skip_logins))
                        Hint(stringResource(Res.string.account_file_preview_warning))
                    }
                }
                items(preview.fileIssues) { issue ->
                    val position = if (preview.source == Source.JSON) Res.string.account_file_item else Res.string.account_file_line
                    Hint(stringResource(position, issue.index, stringResource(issue.reason.messageResource)))
                }
                items(preview.rows, key = { it.account.id }) { row ->
                    val otp = row.account.otp
                    val id = row.account.id
                    Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                        Text(if (otp.issuer.isEmpty()) otp.name else stringResource(Res.string.account_service_and_name, otp.issuer, otp.name))
                        Hint(stringResource(Res.string.transfer_code_details, otp.algorithm.toString(), otp.digits, otp.period))
                        if (row.account.group.isNotEmpty()) Hint(stringResource(Res.string.group_name, row.account.group))
                        when (row.match) {
                            Match.NEW -> Hint(stringResource(Res.string.transfer_new))
                            Match.SAME -> Hint(stringResource(Res.string.transfer_duplicate))
                            Match.CONFLICT -> CheckboxPreference(title = stringResource(Res.string.transfer_keep_both), checked = id in keep,
                                enabled = !state.busy, onCheckedChange = { state.keepConflict(id, it) })
                        }
                    }
                }
                items(preview.rejected) { rejection ->
                    val reason = stringResource(rejection.reason.messageResource)
                    Hint(stringResource(Res.string.transfer_rejection, rejection.page, rejection.item, reason))
                }
            }
            ErrorText(state.error)
            if (preview.canRestore) Primary(stringResource(Res.string.transfer_next), state.busy, state::confirmImport)
            else if (added > 0) Primary(pluralStringResource(Res.plurals.transfer_import_count, added, added), state.busy, state::confirmImport)
            else TextButton(cancel, state::back, Modifier.fillMaxWidth())
        }
    }
}
