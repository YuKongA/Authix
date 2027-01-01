package top.yukonga.authix.ui.transfer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.resources.Res
import top.yukonga.authix.resources.account_file_fix_issues
import top.yukonga.authix.resources.account_file_item
import top.yukonga.authix.resources.account_file_line
import top.yukonga.authix.resources.account_file_preview_warning
import top.yukonga.authix.resources.account_file_private
import top.yukonga.authix.resources.account_file_skip_logins
import top.yukonga.authix.resources.account_service_and_name
import top.yukonga.authix.resources.group_name
import top.yukonga.authix.resources.scan_qr
import top.yukonga.authix.resources.transfer_cancel_import
import top.yukonga.authix.resources.transfer_cancel_restore
import top.yukonga.authix.resources.transfer_code_details
import top.yukonga.authix.resources.transfer_conflict_kept
import top.yukonga.authix.resources.transfer_conflict_skipped
import top.yukonga.authix.resources.transfer_duplicate
import top.yukonga.authix.resources.transfer_excluded
import top.yukonga.authix.resources.transfer_import_count
import top.yukonga.authix.resources.transfer_import_summary
import top.yukonga.authix.resources.transfer_keep_both
import top.yukonga.authix.resources.transfer_keep_existing
import top.yukonga.authix.resources.transfer_new
import top.yukonga.authix.resources.transfer_next
import top.yukonga.authix.resources.transfer_rejection
import top.yukonga.authix.resources.transfer_restore_count
import top.yukonga.authix.resources.transfer_restore_groups
import top.yukonga.authix.resources.transfer_review_import
import top.yukonga.authix.resources.transfer_review_restore
import top.yukonga.authix.resources.transfer_scan_hint
import top.yukonga.authix.resources.transfer_setup_next
import top.yukonga.authix.transfer.ImportPreview
import top.yukonga.authix.transfer.ImportPreview.Match
import top.yukonga.authix.transfer.ImportPreview.Source
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.transfer.google.MigrationRejection
import top.yukonga.authix.transfer.plain.FileIssue
import top.yukonga.authix.ui.AuthixState
import top.yukonga.authix.ui.ErrorBanner
import top.yukonga.authix.ui.GlassPage
import top.yukonga.authix.ui.Hint
import top.yukonga.authix.ui.NoticeCard
import top.yukonga.authix.ui.NoticeTone
import top.yukonga.authix.ui.Primary
import top.yukonga.authix.ui.StatusTag
import top.yukonga.authix.ui.pageScroll
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun CameraScreen(state: AuthixState, host: TransferHost) {
    GlassPage(stringResource(Res.string.scan_qr), scrolled = false, onBack = state::back) { insets ->
        Column(
            Modifier.fillMaxSize().padding(insets).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.weight(1f).fillMaxWidth(), propagateMinConstraints = true) { host.Camera() }
            NoticeCard(NoticeTone.INFO, body = stringResource(Res.string.transfer_scan_hint))
        }
    }
}

private data class ImportRowView(
    val id: String,
    val issuer: String,
    val name: String,
    val group: String,
    val algorithm: String,
    val digits: Int,
    val period: Int,
    val match: Match,
)

private data class ImportView(
    val source: Source,
    val freshRestore: Boolean,
    val canRestore: Boolean,
    val skippedWithoutOtp: Int,
    val rows: List<ImportRowView>,
    val rejected: List<MigrationRejection>,
    val fileIssues: List<FileIssue>,
    val conflicts: Set<String>,
)

private fun ImportPreview.toView(conflicts: Set<String>) = ImportView(
    source = source,
    freshRestore = freshRestore,
    canRestore = canRestore,
    skippedWithoutOtp = skippedWithoutOtp,
    rows = rows.map { row ->
        val otp = row.account.otp
        ImportRowView(row.account.id, otp.issuer, otp.name, row.account.group, otp.algorithm.toString(), otp.digits, otp.period, row.match)
    },
    rejected = rejected,
    fileIssues = fileIssues,
    conflicts = conflicts,
)

private class ImportViewHolder(var value: ImportView? = null)

@Composable
internal fun ImportScreen(state: AuthixState) {
    val live = state.preview
    val liveKeep = state.conflicts
    val liveView = remember(live, liveKeep) { live?.toView(liveKeep) }
    val exitView = remember { ImportViewHolder() }
    if (liveView != null) exitView.value = liveView
    val preview = liveView ?: exitView.value ?: return
    val keep = preview.conflicts
    val interactive = live != null && !state.busy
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
            Modifier.widthIn(max = 720.dp).fillMaxSize()
                .padding(bottom = insets.calculateBottomPadding()).consumeWindowInsets(insets)
                .imePadding().padding(horizontal = 12.dp).padding(bottom = 12.dp),
        ) {
            LazyColumn(
                Modifier.weight(1f).pageScroll(bar),
                state = list,
                overscrollEffect = null,
                contentPadding = PaddingValues(top = insets.calculateTopPadding() + 12.dp, bottom = 4.dp),
            ) {
                item(key = "summary") {
                    Card(Modifier.fillMaxWidth().padding(bottom = 10.dp), insideMargin = PaddingValues(16.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (restore) {
                                Text(
                                    pluralStringResource(Res.plurals.transfer_restore_count, added, added),
                                    style = MiuixTheme.textStyles.title4,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Hint(stringResource(Res.string.transfer_restore_groups))
                            } else {
                                Text(
                                    stringResource(preview.source.labelResource),
                                    style = MiuixTheme.textStyles.title4,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    stringResource(Res.string.transfer_import_summary, added, skipped, rejected),
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                                val showKeepExisting = !preview.freshRestore && preview.rows.isNotEmpty()
                                val showSkipLogins = preview.skippedWithoutOtp > 0
                                if (showKeepExisting || showSkipLogins || preview.canRestore) {
                                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                                }
                                if (showKeepExisting) Hint(stringResource(Res.string.transfer_keep_existing))
                                if (showSkipLogins) Hint(stringResource(Res.string.account_file_skip_logins))
                            }
                            if (preview.canRestore) Hint(stringResource(Res.string.transfer_setup_next))
                        }
                    }
                }
                if (preview.source == Source.JSON || preview.source == Source.CSV || preview.source == Source.TXT) {
                    item(key = "plaintext-warning") {
                        val warning = if (added > 0 && skipped == 0 && rejected == 0) {
                            Res.string.account_file_preview_warning
                        } else {
                            Res.string.account_file_private
                        }
                        NoticeCard(NoticeTone.WARNING, Modifier.padding(bottom = 10.dp), body = stringResource(warning))
                    }
                }
                items(preview.rows, key = { it.id }) { row ->
                    val id = row.id
                    val conflict = row.match == Match.CONFLICT
                    val selected = conflict && id in keep
                    Card(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                        Column(
                            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            val name = if (row.issuer.isEmpty()) row.name else stringResource(Res.string.account_service_and_name, row.issuer, row.name)
                            Text(name, fontWeight = FontWeight.SemiBold)
                            Hint(stringResource(Res.string.transfer_code_details, row.algorithm, row.digits, row.period))
                            if (row.group.isNotEmpty()) Hint(stringResource(Res.string.group_name, row.group))
                            if (newCount != preview.rows.size) {
                                val (status, tone) = when (row.match) {
                                    Match.NEW -> Res.string.transfer_new to NoticeTone.SUCCESS

                                    Match.SAME -> Res.string.transfer_duplicate to NoticeTone.NEUTRAL

                                    Match.CONFLICT -> if (selected) {
                                        Res.string.transfer_conflict_kept to NoticeTone.INFO
                                    } else {
                                        Res.string.transfer_conflict_skipped to NoticeTone.WARNING
                                    }
                                }
                                StatusTag(stringResource(status), tone, Modifier.padding(top = 4.dp))
                            }
                        }
                        if (conflict) {
                            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                            CheckboxPreference(
                                title = stringResource(Res.string.transfer_keep_both),
                                checked = selected,
                                enabled = interactive,
                                onCheckedChange = { if (interactive) state.keepConflict(id, it) },
                            )
                        }
                    }
                }
                if (rejected > 0) {
                    item(key = "excluded-header") {
                        Column(
                            Modifier.padding(bottom = if (preview.fileIssues.isNotEmpty()) 10.dp else 0.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SmallTitle(
                                stringResource(Res.string.transfer_excluded),
                                insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            )
                            if (preview.fileIssues.isNotEmpty()) {
                                NoticeCard(NoticeTone.WARNING, body = stringResource(Res.string.account_file_fix_issues))
                            }
                        }
                    }
                    val issueCount = preview.fileIssues.size
                    val totalExcluded = issueCount + preview.rejected.size
                    splicedCardItems(count = totalExcluded, keyPrefix = "excluded") { index ->
                        if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                        val text = if (index < issueCount) {
                            val issue = preview.fileIssues[index]
                            val position = if (preview.source == Source.JSON) Res.string.account_file_item else Res.string.account_file_line
                            stringResource(position, issue.index, stringResource(issue.reason.messageResource))
                        } else {
                            val rejection = preview.rejected[index - issueCount]
                            stringResource(
                                Res.string.transfer_rejection,
                                rejection.page,
                                rejection.item,
                                stringResource(rejection.reason.messageResource),
                            )
                        }
                        ExcludedRow(text)
                    }
                }
            }
            ErrorBanner(state.error, Modifier.padding(top = 12.dp))
            Spacer(Modifier.height(12.dp))
            if (preview.canRestore) {
                Primary(stringResource(Res.string.transfer_next), !interactive, { if (interactive) state.confirmImport() })
            } else if (added > 0) {
                Primary(pluralStringResource(Res.plurals.transfer_import_count, added, added), !interactive, { if (interactive) state.confirmImport() })
            } else {
                TextButton(cancel, state::back, Modifier.fillMaxWidth())
            }
        }
    }
}

// Lazy segmented card matching Miuix's grouped card seam-bleed rule for long lists.
private fun LazyListScope.splicedCardItems(
    count: Int,
    keyPrefix: String,
    row: @Composable ColumnScope.(Int) -> Unit,
) {
    if (count <= 0) return
    items(
        count = count,
        key = { "$keyPrefix:$it" },
        contentType = { keyPrefix },
    ) { index ->
        val colors = MiuixTheme.colorScheme
        val fill = colors.surfaceContainer
        val last = index == count - 1
        val top = if (index == 0) 16.dp else 0.dp
        val bottom = if (last) 16.dp else 0.dp
        val base = Modifier.fillMaxWidth().padding(bottom = if (last) 12.dp else 0.dp)
        val joined = if (!last && bottom == 0.dp && fill.alpha == 1f) {
            base.drawBehind {
                if (size.height <= 0f) return@drawBehind
                val y = (size.height - 2f).coerceAtLeast(0f)
                drawRect(fill, Offset(0f, y), Size(size.width, size.height + 2f - y))
            }
        } else {
            base
        }
        val surface = if (top == 0.dp && bottom == 0.dp) {
            joined.background(fill)
        } else {
            joined.squircleSurface(fill, top, top, bottom, bottom)
        }
        CompositionLocalProvider(LocalContentColor provides colors.onSurfaceContainer) {
            Column(modifier = surface) { row(index) }
        }
    }
}

@Composable
private fun ExcludedRow(text: String) {
    Text(
        text,
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.onSurfaceSecondary,
    )
}
