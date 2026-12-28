package top.yukonga.authix.ui.transfer

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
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
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
    val newCount = remember(preview) { preview.rows.count { it.match == Match.NEW } }
    val added = newCount + keep.size
    val skipped = preview.rows.size - added + preview.skippedWithoutOtp
    val rejected = preview.rejected.size + preview.fileIssues.size
    val list = rememberLazyListState()
    val bar = MiuixScrollBehavior()
    val restore = preview.freshRestore && preview.source == Source.BACKUP
    val title = stringResource(if (restore) Res.string.transfer_review_restore else Res.string.transfer_review_import)
    val cancel = stringResource(if (restore) Res.string.transfer_cancel_restore else Res.string.transfer_cancel_import)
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
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (restore) {
                            Text(pluralStringResource(Res.plurals.transfer_restore_count, added, added), style = MiuixTheme.textStyles.title4)
                            Hint(stringResource(Res.string.transfer_restore_groups))
                        } else {
                            Text(stringResource(preview.source.labelResource), style = MiuixTheme.textStyles.title4)
                            Text(stringResource(Res.string.transfer_import_summary, added, skipped, rejected))
                            if (!preview.freshRestore && preview.rows.isNotEmpty()) Hint(stringResource(Res.string.transfer_keep_existing))
                            if (preview.skippedWithoutOtp > 0) Hint(stringResource(Res.string.account_file_skip_logins))
                        }
                        if (preview.canRestore) Hint(stringResource(Res.string.transfer_setup_next))
                    }
                }
                if (preview.source == Source.JSON || preview.source == Source.CSV || preview.source == Source.TXT) {
                    item {
                        val warning = if (added > 0 && skipped == 0 && rejected == 0) {
                            Res.string.account_file_preview_warning
                        } else Res.string.account_file_private
                        Text(stringResource(warning), style = MiuixTheme.textStyles.body1)
                    }
                }
                items(preview.rows, key = { it.account.id }) { row ->
                    val otp = row.account.otp
                    val id = row.account.id
                    val conflict = row.match == Match.CONFLICT
                    val selected = conflict && id in keep
                    Card(Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.padding(horizontal = 16.dp).padding(top = 12.dp, bottom = if (conflict) 0.dp else 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            val name = if (otp.issuer.isEmpty()) otp.name else stringResource(Res.string.account_service_and_name, otp.issuer, otp.name)
                            Text(name, fontWeight = FontWeight.SemiBold)
                            Hint(stringResource(Res.string.transfer_code_details, otp.algorithm.toString(), otp.digits, otp.period))
                            if (row.account.group.isNotEmpty()) Hint(stringResource(Res.string.group_name, row.account.group))
                            if (newCount != preview.rows.size) {
                                val status = when (row.match) {
                                    Match.NEW -> Res.string.transfer_new
                                    Match.SAME -> Res.string.transfer_duplicate
                                    Match.CONFLICT -> if (selected) Res.string.transfer_conflict_kept else Res.string.transfer_conflict_skipped
                                }
                                Text(stringResource(status), style = MiuixTheme.textStyles.subtitle, fontWeight = FontWeight.Medium)
                            }
                        }
                        if (conflict) {
                            CheckboxPreference(title = stringResource(Res.string.transfer_keep_both), checked = selected,
                                enabled = !state.busy, onCheckedChange = { state.keepConflict(id, it) })
                        }
                    }
                }
                if (rejected > 0) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(stringResource(Res.string.transfer_excluded), style = MiuixTheme.textStyles.title4)
                            if (preview.fileIssues.isNotEmpty()) Hint(stringResource(Res.string.account_file_fix_issues))
                        }
                    }
                    items(preview.fileIssues) { issue ->
                        val position = if (preview.source == Source.JSON) Res.string.account_file_item else Res.string.account_file_line
                        Text(stringResource(position, issue.index, stringResource(issue.reason.messageResource)))
                    }
                    items(preview.rejected) { rejection ->
                        val reason = stringResource(rejection.reason.messageResource)
                        Text(stringResource(Res.string.transfer_rejection, rejection.page, rejection.item, reason))
                    }
                }
            }
            ErrorText(state.error)
            if (preview.canRestore) Primary(stringResource(Res.string.transfer_next), state.busy, state::confirmImport)
            else if (added > 0) Primary(pluralStringResource(Res.plurals.transfer_import_count, added, added), state.busy, state::confirmImport)
            else TextButton(cancel, state::back, Modifier.fillMaxWidth())
        }
    }
}
