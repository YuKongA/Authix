package top.yukonga.authix.ui.security

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.resources.Res
import top.yukonga.authix.resources.account_file_export
import top.yukonga.authix.resources.account_file_export_hint
import top.yukonga.authix.resources.account_file_import
import top.yukonga.authix.resources.account_file_import_hint
import top.yukonga.authix.resources.add_password
import top.yukonga.authix.resources.add_password_details
import top.yukonga.authix.resources.add_password_hint
import top.yukonga.authix.resources.allow_screenshots
import top.yukonga.authix.resources.allow_screenshots_hint
import top.yukonga.authix.resources.app_name
import top.yukonga.authix.resources.appearance
import top.yukonga.authix.resources.auto_prompt
import top.yukonga.authix.resources.auto_prompt_hint
import top.yukonga.authix.resources.background_blur
import top.yukonga.authix.resources.background_blur_hint
import top.yukonga.authix.resources.change_password
import top.yukonga.authix.resources.change_password_hint
import top.yukonga.authix.resources.change_password_summary
import top.yukonga.authix.resources.cross_axis_interception
import top.yukonga.authix.resources.cross_axis_interception_hint
import top.yukonga.authix.resources.data_management
import top.yukonga.authix.resources.device_check
import top.yukonga.authix.resources.device_enable
import top.yukonga.authix.resources.device_enable_hint
import top.yukonga.authix.resources.device_fallback
import top.yukonga.authix.resources.device_keep_password
import top.yukonga.authix.resources.device_lock_needed
import top.yukonga.authix.resources.device_rebind
import top.yukonga.authix.resources.device_rebind_after_lock
import top.yukonga.authix.resources.device_rebind_hint
import top.yukonga.authix.resources.device_remove
import top.yukonga.authix.resources.device_replace_hint
import top.yukonga.authix.resources.device_unlock
import top.yukonga.authix.resources.device_unlock_hint
import top.yukonga.authix.resources.disable_app_lock
import top.yukonga.authix.resources.disable_app_lock_hint
import top.yukonga.authix.resources.effect_unavailable
import top.yukonga.authix.resources.enable_app_lock
import top.yukonga.authix.resources.encrypted_backup
import top.yukonga.authix.resources.encrypted_backup_hint
import top.yukonga.authix.resources.existing_accounts
import top.yukonga.authix.resources.general
import top.yukonga.authix.resources.icon_packs
import top.yukonga.authix.resources.icon_packs_summary
import top.yukonga.authix.resources.import_backup
import top.yukonga.authix.resources.import_backup_hint
import top.yukonga.authix.resources.import_icon_pack_hint
import top.yukonga.authix.resources.lock_15_seconds
import top.yukonga.authix.resources.lock_1_minute
import top.yukonga.authix.resources.lock_30_seconds
import top.yukonga.authix.resources.lock_5_seconds
import top.yukonga.authix.resources.lock_delay
import top.yukonga.authix.resources.lock_delay_hint
import top.yukonga.authix.resources.lock_immediately
import top.yukonga.authix.resources.lock_off_hint
import top.yukonga.authix.resources.lock_off_warning
import top.yukonga.authix.resources.password_confirm
import top.yukonga.authix.resources.password_current
import top.yukonga.authix.resources.password_current_required
import top.yukonga.authix.resources.password_new
import top.yukonga.authix.resources.password_save
import top.yukonga.authix.resources.restore_backup
import top.yukonga.authix.resources.retry
import top.yukonga.authix.resources.security
import top.yukonga.authix.resources.settings
import top.yukonga.authix.resources.show_edit_secret
import top.yukonga.authix.resources.show_edit_secret_hint
import top.yukonga.authix.resources.show_icons
import top.yukonga.authix.resources.show_icons_hint
import top.yukonga.authix.resources.show_next_code
import top.yukonga.authix.resources.show_next_code_hint
import top.yukonga.authix.resources.smooth_corners
import top.yukonga.authix.resources.smooth_corners_hint
import top.yukonga.authix.resources.tap_to_copy
import top.yukonga.authix.resources.tap_to_copy_hint
import top.yukonga.authix.resources.theme_dark
import top.yukonga.authix.resources.theme_light
import top.yukonga.authix.resources.theme_mode
import top.yukonga.authix.resources.theme_mode_hint
import top.yukonga.authix.resources.theme_system
import top.yukonga.authix.resources.unlock
import top.yukonga.authix.resources.unlock_hint
import top.yukonga.authix.resources.verify_continue
import top.yukonga.authix.resources.verify_disable
import top.yukonga.authix.security.DeviceBinding
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.ui.AppDisplay
import top.yukonga.authix.ui.Appearance
import top.yukonga.authix.ui.AuthixMark
import top.yukonga.authix.ui.AuthixState
import top.yukonga.authix.ui.CardItem
import top.yukonga.authix.ui.ErrorBanner
import top.yukonga.authix.ui.Form
import top.yukonga.authix.ui.GlassPage
import top.yukonga.authix.ui.LocalPageBackdrop
import top.yukonga.authix.ui.LocalScreenshotProtectionSupported
import top.yukonga.authix.ui.ModalFocus
import top.yukonga.authix.ui.NoticeCard
import top.yukonga.authix.ui.NoticeTone
import top.yukonga.authix.ui.Page
import top.yukonga.authix.ui.PreferenceGroup
import top.yukonga.authix.ui.Primary
import top.yukonga.authix.ui.SecretCardGroup
import top.yukonga.authix.ui.SecretInput
import top.yukonga.authix.ui.SmoothSpacedColumn
import top.yukonga.authix.ui.coveredPage
import top.yukonga.authix.ui.errorMessage
import top.yukonga.authix.ui.groupedCardItems
import top.yukonga.authix.ui.noticeSwapTransition
import top.yukonga.authix.ui.pageScroll
import top.yukonga.authix.ui.passwordError
import top.yukonga.authix.ui.rememberGateControlsEnterTransition
import top.yukonga.authix.ui.rememberGateControlsExitTransition
import top.yukonga.authix.ui.safeInsets
import top.yukonga.authix.ui.transfer.ResumeFile
import top.yukonga.authix.vault.Protection
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.squircle.isSquircleEnabled
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

@Composable
internal fun UnlockScreen(page: Page, state: AuthixState, device: DeviceUnlock, host: TransferHost) {
    val skip = remember { ModalFocus() }
    val interactive = state.display == AppDisplay.FOREGROUND
    val showUnlockHint = page == Page.LOCKED && state.protection != Protection.AUTOMATIC
    GateFrame(
        modifier = skip.background(),
        subtitle = if (showUnlockHint) ({ UnlockHint() }) else null,
    ) {
        when (page) {
            Page.LOADING -> {
                val loadingError = state.error
                CapturedAnimatedVisibility(
                    visible = interactive && loadingError != null,
                    enter = rememberGateControlsEnterTransition(),
                    exit = rememberGateControlsExitTransition(),
                    label = "LoadingControls",
                ) {
                    if (loadingError != null) {
                        SmoothSpacedColumn(spacing = 12.dp, modifier = Modifier.fillMaxWidth()) {
                            NoticeCard(NoticeTone.ERROR, body = errorMessage(loadingError), live = true)
                            Primary(stringResource(Res.string.retry), state.busy, state::start)
                        }
                    }
                }
            }

            Page.CREATE -> AnimatedContent(
                targetState = state.fileWaiting,
                modifier = Modifier.fillMaxWidth(),
                transitionSpec = { noticeSwapTransition() },
                label = "CreateGateMode",
            ) { waiting ->
                if (waiting) {
                    ResumeFile(state)
                } else {
                    SmoothSpacedColumn(spacing = 12.dp, modifier = Modifier.fillMaxWidth()) {
                        ProtectionOptions(page, state, device, skip)
                        PreferenceGroup(stringResource(Res.string.existing_accounts)) {
                            ArrowPreference(stringResource(Res.string.restore_backup), onClick = host::openBackup, enabled = !state.busy)
                            ArrowPreference(stringResource(Res.string.account_file_import), onClick = host::openAccounts, enabled = !state.busy)
                        }
                    }
                }
            }

            else -> Authorization(state, device, stringResource(Res.string.unlock), state::unlock)
        }
    }
}

@Composable
internal fun SystemGate(locked: Boolean) {
    GateFrame(coveredPage, subtitle = if (locked) ({ UnlockHint() }) else null)
}

@Composable
internal fun UnlockCurtain(locked: Boolean, modifier: Modifier = Modifier) {
    GateFrame(
        modifier = modifier.clearAndSetSemantics { },
        subtitle = if (locked) ({ UnlockHint() }) else null,
    )
}

@Composable
internal fun UnlockHint(modifier: Modifier = Modifier) {
    Text(
        stringResource(Res.string.unlock_hint),
        modifier.fillMaxWidth(),
        style = MiuixTheme.textStyles.footnote1,
        textAlign = TextAlign.Center,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}

@Composable
private fun GateFrame(
    modifier: Modifier = Modifier,
    subtitle: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit = {},
) {
    val colors = MiuixTheme.colorScheme
    Scaffold(modifier = modifier, contentWindowInsets = safeInsets()) { padding ->
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(lerp(colors.surface, colors.primary, .16f), colors.surface, colors.surface),
                ),
            ),
        )
        BoxWithConstraints(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding().overScrollVertical(),
            contentAlignment = Alignment.TopCenter,
        ) {
            val viewportHeight = maxHeight
            Layout(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState(), overscrollEffect = null),
                content = {
                    SmoothSpacedColumn(
                        spacing = 12.dp,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AuthixMark(size = 88.dp)
                        Text(stringResource(Res.string.app_name), fontWeight = FontWeight.SemiBold, fontSize = 34.sp)
                        if (subtitle != null) subtitle()
                    }
                    SmoothSpacedColumn(
                        spacing = 12.dp,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        content()
                    }
                },
            ) { measurables, constraints ->
                val viewportPx = viewportHeight.roundToPx()
                val childConstraints = constraints.copy(minHeight = 0)
                val hero = measurables[0].measure(childConstraints)
                val body = measurables[1].measure(childConstraints)
                val topPadding = 24.dp.roundToPx()
                val bottomPadding = 24.dp.roundToPx()
                val minGap = 24.dp.roundToPx()
                val hasBody = body.height > 0
                val minRequired = topPadding + hero.height + (if (hasBody) minGap + body.height else 0) + bottomPadding
                if (minRequired <= viewportPx) {
                    val freeSpace = viewportPx - minRequired
                    val liftThreshold = 140.dp.roundToPx()
                    val maxBottomLift = minOf((viewportPx * 0.08f).toInt(), 64.dp.roundToPx())
                    val bottomLift = (((freeSpace - liftThreshold).coerceAtLeast(0)) * 0.35f).toInt()
                        .coerceAtMost(maxBottomLift)
                    val maxSpan = 580.dp.roundToPx()
                    val preferredHeroY = (viewportPx * 0.19f).toInt().coerceAtLeast(topPadding)
                    val bottomEdge = minOf(viewportPx - bottomPadding - bottomLift, preferredHeroY + maxSpan)
                    val bodyY = if (hasBody) {
                        (bottomEdge - body.height).coerceAtLeast(topPadding + hero.height + minGap)
                    } else {
                        bottomEdge
                    }
                    val spaceAboveBody = (bodyY - hero.height - minGap - topPadding).coerceAtLeast(0)
                    val heroY = topPadding + minOf(
                        (preferredHeroY - topPadding).coerceAtLeast(0),
                        (spaceAboveBody * 0.45f).toInt(),
                    )
                    layout(maxOf(hero.width, body.width), viewportPx) {
                        hero.placeRelative(0, heroY)
                        if (hasBody) body.placeRelative(0, bodyY)
                    }
                } else {
                    val heroY = topPadding
                    val bodyY = heroY + hero.height + minGap
                    layout(maxOf(hero.width, body.width), minRequired) {
                        hero.placeRelative(0, heroY)
                        if (hasBody) body.placeRelative(0, bodyY)
                    }
                }
            }
        }
    }
}

private val delays = listOf(0L, 5_000L, 15_000L, 30_000L, 60_000L)
private val delayLabels = listOf(
    Res.string.lock_immediately,
    Res.string.lock_5_seconds,
    Res.string.lock_15_seconds,
    Res.string.lock_30_seconds,
    Res.string.lock_1_minute,
)
private val modes = Appearance.entries.map {
    when (it) {
        Appearance.SYSTEM -> Res.string.theme_system
        Appearance.LIGHT -> Res.string.theme_light
        Appearance.DARK -> Res.string.theme_dark
    }
}

private fun MutableList<CardItem>.addDevicePreference(state: AuthixState, device: DeviceUnlock, configured: Boolean) {
    val available = device.available
    val status = state.binding
    if (configured && status != DeviceBinding.READY) {
        val invalid = status == DeviceBinding.INVALIDATED
        add(
            CardItem("deviceRebind") {
                val summary = when {
                    status == null -> stringResource(Res.string.device_check)
                    !invalid -> stringResource(Res.string.device_fallback)
                    !available -> stringResource(Res.string.device_rebind_after_lock)
                    else -> stringResource(Res.string.device_rebind_hint)
                }
                ArrowPreference(
                    title = stringResource(if (invalid) Res.string.device_rebind else Res.string.device_unlock),
                    summary = summary,
                    enabled = invalid && available && !state.busy,
                    onClick = { state.go(Page.ENABLE) },
                )
            },
        )
        add(
            CardItem("deviceRemove", visible = status != null) {
                ArrowPreference(
                    title = stringResource(Res.string.device_remove),
                    summary = stringResource(Res.string.device_keep_password),
                    enabled = !state.busy,
                    onClick = { state.disable(device) },
                )
            },
        )
    } else {
        add(
            CardItem("deviceUnlock") {
                SwitchPreference(
                    checked = configured && available,
                    onCheckedChange = { if (it) state.go(Page.ENABLE) else state.disable(device) },
                    title = stringResource(Res.string.device_unlock),
                    summary = stringResource(if (available) Res.string.device_unlock_hint else Res.string.device_lock_needed),
                    enabled = available && !state.busy,
                )
            },
        )
    }
}

@Composable
internal fun SettingsScreen(state: AuthixState, device: DeviceUnlock, host: TransferHost) {
    val mode = state.protection ?: return
    val scene = LocalPageBackdrop.current
    val shaders = isRuntimeShaderSupported()
    val screenshotProtectionSupported = LocalScreenshotProtectionSupported.current
    val listState = rememberLazyListState()
    val bar = MiuixScrollBehavior()
    val error = state.error
    LaunchedEffect(state.onSettings, error) {
        if (state.onSettings && error != null) listState.animateScrollToItem(0)
    }
    GlassPage(
        title = stringResource(Res.string.settings),
        scrolled = listState.canScrollBackward,
        scroll = bar,
    ) { insets ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize()
                .consumeWindowInsets(insets)
                .imePadding()
                .pageScroll(bar),
            overscrollEffect = null,
            contentPadding = PaddingValues(
                top = insets.calculateTopPadding() + 4.dp,
                bottom = insets.calculateBottomPadding() + 12.dp,
            ),
        ) {
            item(key = "settings-error") {
                ErrorBanner(
                    message = if (state.onSettings) error else null,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
                ) { state.error = null }
            }

            item(key = "security-title") {
                SmallTitle(stringResource(Res.string.security), insideMargin = PaddingValues(horizontal = 28.dp, vertical = 8.dp))
            }
            groupedCardItems(
                keyPrefix = "security",
                items = buildList {
                    if (mode == Protection.AUTOMATIC) {
                        add(
                            CardItem("enableLock") {
                                ArrowPreference(
                                    title = stringResource(Res.string.enable_app_lock),
                                    summary = stringResource(Res.string.lock_off_hint),
                                    onClick = { state.go(Page.LOCK_SETUP) },
                                )
                            },
                        )
                    } else {
                        if (mode.hasPassword) {
                            addDevicePreference(state, device, mode.hasDevice)
                        }
                        add(
                            CardItem("password") {
                                ArrowPreference(
                                    title = stringResource(if (mode.hasPassword) Res.string.change_password else Res.string.add_password),
                                    summary = stringResource(if (mode.hasPassword) Res.string.change_password_summary else Res.string.add_password_hint),
                                    onClick = { state.go(Page.PASSWORD) },
                                    enabled = !state.busy,
                                )
                            },
                        )
                        add(
                            CardItem("autoPrompt") {
                                SwitchPreference(
                                    checked = state.autoPrompt,
                                    onCheckedChange = state::changeAutoPrompt,
                                    title = stringResource(Res.string.auto_prompt),
                                    summary = stringResource(Res.string.auto_prompt_hint),
                                )
                            },
                        )
                        add(
                            CardItem("lockDelay") {
                                GlassDropdownPreference(
                                    title = stringResource(Res.string.lock_delay),
                                    summary = stringResource(Res.string.lock_delay_hint),
                                    items = delayLabels.map { stringResource(it) },
                                    selectedIndex = delays.indexOf(state.timeout).coerceAtLeast(0),
                                    backdrop = scene,
                                    onSelectedIndexChange = { state.setLockDelay(delays[it]) },
                                )
                            },
                        )
                        add(
                            CardItem("disableLock") {
                                ArrowPreference(
                                    title = stringResource(Res.string.disable_app_lock),
                                    summary = stringResource(Res.string.disable_app_lock_hint),
                                    onClick = { state.go(Page.REMOVE_LOCK) },
                                    enabled = !state.busy,
                                )
                            },
                        )
                    }
                    if (screenshotProtectionSupported) {
                        add(
                            CardItem("allowScreenshots") {
                                SwitchPreference(
                                    checked = state.allowScreenshots,
                                    onCheckedChange = state::changeAllowScreenshots,
                                    title = stringResource(Res.string.allow_screenshots),
                                    summary = stringResource(Res.string.allow_screenshots_hint),
                                )
                            },
                        )
                    }
                    add(
                        CardItem("showEditSecret") {
                            SwitchPreference(
                                checked = state.showEditSecret,
                                onCheckedChange = state::changeShowEditSecret,
                                title = stringResource(Res.string.show_edit_secret),
                                summary = stringResource(Res.string.show_edit_secret_hint),
                            )
                        },
                    )
                },
            )

            item(key = "data-title") {
                SmallTitle(stringResource(Res.string.data_management), insideMargin = PaddingValues(horizontal = 28.dp, vertical = 8.dp))
            }
            groupedCardItems(
                keyPrefix = "data",
                items = listOf(
                    CardItem("importBackup") {
                        ArrowPreference(
                            title = stringResource(Res.string.import_backup),
                            summary = stringResource(Res.string.import_backup_hint),
                            onClick = host::openBackup,
                            enabled = !state.busy && state.progress == null,
                        )
                    },
                    CardItem("encryptedBackup") {
                        ArrowPreference(
                            title = stringResource(Res.string.encrypted_backup),
                            summary = stringResource(Res.string.encrypted_backup_hint),
                            onClick = { state.go(Page.BACKUP_START) },
                            enabled = !state.busy,
                        )
                    },
                    CardItem("importAccounts") {
                        ArrowPreference(
                            title = stringResource(Res.string.account_file_import),
                            summary = stringResource(Res.string.account_file_import_hint),
                            onClick = host::openAccounts,
                            enabled = !state.busy && state.progress == null,
                        )
                    },
                    CardItem("exportAccounts") {
                        ArrowPreference(
                            title = stringResource(Res.string.account_file_export),
                            summary = stringResource(Res.string.account_file_export_hint),
                            onClick = { state.go(Page.EXPORT_START) },
                            enabled = !state.busy && state.accounts.isNotEmpty(),
                        )
                    },
                ),
            )

            item(key = "general-title") {
                SmallTitle(stringResource(Res.string.general), insideMargin = PaddingValues(horizontal = 28.dp, vertical = 8.dp))
            }
            groupedCardItems(
                keyPrefix = "general",
                items = listOf(
                    CardItem("tapToCopy") {
                        SwitchPreference(
                            checked = state.tapToCopy,
                            onCheckedChange = state::changeTapToCopy,
                            title = stringResource(Res.string.tap_to_copy),
                            summary = stringResource(Res.string.tap_to_copy_hint),
                        )
                    },
                    CardItem("showNextCode") {
                        SwitchPreference(
                            checked = state.showNextCode,
                            onCheckedChange = state::changeShowNextCode,
                            title = stringResource(Res.string.show_next_code),
                            summary = stringResource(Res.string.show_next_code_hint),
                        )
                    },
                    CardItem("crossAxis") {
                        SwitchPreference(
                            checked = state.crossAxisInterception,
                            onCheckedChange = state::changeCrossAxisInterception,
                            title = stringResource(Res.string.cross_axis_interception),
                            summary = stringResource(Res.string.cross_axis_interception_hint),
                        )
                    },
                ),
            )

            item(key = "appearance-title") {
                SmallTitle(stringResource(Res.string.appearance), insideMargin = PaddingValues(horizontal = 28.dp, vertical = 8.dp))
            }
            groupedCardItems(
                keyPrefix = "appearance",
                items = listOf(
                    CardItem("theme") {
                        GlassDropdownPreference(
                            title = stringResource(Res.string.theme_mode),
                            summary = stringResource(Res.string.theme_mode_hint),
                            items = modes.map { stringResource(it) },
                            selectedIndex = state.appearance.ordinal,
                            onSelectedIndexChange = { state.theme(Appearance.entries[it]) },
                            backdrop = scene,
                        )
                    },
                    CardItem("blur") {
                        SwitchPreference(
                            checked = scene != null,
                            onCheckedChange = state::changeBlur,
                            title = stringResource(Res.string.background_blur),
                            summary = stringResource(if (shaders) Res.string.background_blur_hint else Res.string.effect_unavailable),
                            enabled = shaders,
                        )
                    },
                    CardItem("corners") {
                        SwitchPreference(
                            checked = isSquircleEnabled(),
                            onCheckedChange = state::changeCorners,
                            title = stringResource(Res.string.smooth_corners),
                            summary = stringResource(if (shaders) Res.string.smooth_corners_hint else Res.string.effect_unavailable),
                            enabled = shaders,
                        )
                    },
                    CardItem("showIcons") {
                        SwitchPreference(
                            checked = state.showIcons,
                            onCheckedChange = state::changeShowIcons,
                            title = stringResource(Res.string.show_icons),
                            summary = stringResource(Res.string.show_icons_hint),
                        )
                    },
                    CardItem("iconPacks", visible = state.showIcons) {
                        val count = state.iconPacks.size
                        ArrowPreference(
                            title = stringResource(Res.string.icon_packs),
                            summary = if (count == 0) {
                                stringResource(Res.string.import_icon_pack_hint)
                            } else {
                                stringResource(Res.string.icon_packs_summary, count)
                            },
                            onClick = { state.go(Page.ICON_PACKS) },
                            enabled = !state.busy,
                        )
                    },
                ),
            )
        }
    }
}

@Composable
internal fun SecurityScreen(page: Page, state: AuthixState, device: DeviceUnlock) {
    val mode = state.protection ?: return
    if (page == Page.REMOVE_LOCK) {
        Form(stringResource(Res.string.disable_app_lock), onBack = state::back) {
            NoticeCard(NoticeTone.WARNING, body = stringResource(Res.string.lock_off_warning))
            if (mode != Protection.AUTOMATIC) {
                Authorization(state, device, stringResource(Res.string.verify_disable)) { state.removeLock(it, device) }
            }
        }
        return
    }
    val enable = page == Page.ENABLE
    val current = remember { TextFieldState() }
    val new = remember { TextFieldState() }
    val confirm = remember { TextFieldState() }
    val title = when {
        enable -> stringResource(if (mode.hasDevice) Res.string.device_rebind else Res.string.device_enable)
        mode.hasPassword -> stringResource(Res.string.change_password)
        else -> stringResource(Res.string.add_password)
    }
    Form(title, onBack = state::back) {
        NoticeCard(
            tone = if (enable && !mode.hasDevice) NoticeTone.WARNING else NoticeTone.INFO,
            body = when {
                enable && mode.hasDevice -> stringResource(Res.string.device_replace_hint)
                enable -> stringResource(Res.string.device_enable_hint)
                mode.hasPassword -> stringResource(Res.string.change_password_hint)
                else -> stringResource(Res.string.add_password_details)
            },
        )
        SecretCardGroup {
            if (mode.hasPassword) {
                SecretInput(
                    stringResource(Res.string.password_current),
                    current,
                    !state.busy,
                    imeAction = if (enable) ImeAction.Done else ImeAction.Next,
                )
            }
            if (!enable) {
                SecretInput(stringResource(Res.string.password_new), new, !state.busy, imeAction = ImeAction.Next)
                SecretInput(stringResource(Res.string.password_confirm), confirm, !state.busy, imeAction = ImeAction.Done)
            }
        }
        ErrorBanner(state.error)
        Primary(stringResource(if (enable || !mode.hasPassword) Res.string.verify_continue else Res.string.password_save), state.busy) {
            val old = current.text.toString()
            if (mode.hasPassword && old.isEmpty()) {
                state.error = Res.string.password_current_required
            } else if (enable) {
                state.enable(old, device)
            } else {
                val value = new.text.toString()
                state.error = passwordError(value, confirm.text.toString())
                if (state.error == null) state.changePassword(old, value, device)
            }
        }
    }
}
