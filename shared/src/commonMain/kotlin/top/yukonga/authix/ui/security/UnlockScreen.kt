package top.yukonga.authix.ui.security

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.resources.*
import top.yukonga.authix.security.DeviceBinding
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.ui.transfer.ResumeFile
import top.yukonga.authix.ui.*
import top.yukonga.authix.vault.Protection
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.squircle.isSquircleEnabled
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

@Composable
internal fun UnlockScreen(page: Page, state: AuthixState, device: DeviceUnlock, host: TransferHost) {
    val skip = remember { ModalFocus() }
    GateFrame(skip.background()) { backdrop ->
        when (page) {
            Page.LOADING -> {
                ErrorBanner(state.error)
                if (state.error != null) Primary(stringResource(Res.string.retry), state.busy, state::start)
            }
            Page.CREATE -> if (state.fileWaiting) ResumeFile(state) else {
                ProtectionOptions(page, state, device, skip, backdrop)
                PreferenceGroup(stringResource(Res.string.existing_accounts)) {
                    ArrowPreference(stringResource(Res.string.restore_backup), onClick = host::openBackup, enabled = !state.busy)
                    ArrowPreference(stringResource(Res.string.account_file_import), onClick = host::openAccounts, enabled = !state.busy)
                }
            }
            else -> {
                val mode = state.protection
                if (state.error == null && (mode == Protection.PASSWORD || state.binding == DeviceBinding.READY)) {
                    UnlockHint()
                }
                Authorization(state, device, stringResource(Res.string.unlock), backdrop, state::unlock)
            }
        }
    }
}

@Composable
internal fun SystemGate(locked: Boolean) {
    GateFrame(coveredPage) { if (locked) UnlockHint() }
}

@Composable
private fun UnlockHint() {
    Text(stringResource(Res.string.unlock_hint), style = MiuixTheme.textStyles.footnote1,
        textAlign = TextAlign.Center, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
}

@Composable
private fun GateFrame(modifier: Modifier, content: @Composable (LayerBackdrop?) -> Unit) {
    val colors = MiuixTheme.colorScheme
    val backdrop = if (LocalPageBackdrop.current != null) rememberLayerBackdrop() else null
    // Only the decorative background is sampled. The secure fields never sample themselves.
    Scaffold(modifier = modifier, contentWindowInsets = safeInsets()) { padding ->
        val recording = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier
        Box(Modifier.fillMaxSize().then(recording).background(Brush.verticalGradient(
            listOf(lerp(colors.surface, colors.primary, .16f), colors.surface, colors.surface),
        )))
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding().overScrollVertical(), Alignment.Center) {
            Column(
                Modifier.widthIn(max = 480.dp).fillMaxWidth()
                    .verticalScroll(rememberScrollState(), overscrollEffect = null).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Image(painterResource(Res.drawable.mark), null, Modifier.size(88.dp))
                Text(stringResource(Res.string.app_name), fontWeight = FontWeight.SemiBold, fontSize = 34.sp)
                content(backdrop)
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

@Composable
private fun DevicePreference(state: AuthixState, device: DeviceUnlock, configured: Boolean) {
    val available = remember(device) { device.available }
    val status = state.binding
    if (configured && status != DeviceBinding.READY) {
        val invalid = status == DeviceBinding.INVALIDATED
        val summary = when {
            status == null -> stringResource(Res.string.device_check)
            !invalid -> stringResource(Res.string.device_fallback)
            !available -> stringResource(Res.string.device_rebind_after_lock)
            else -> stringResource(Res.string.device_rebind_hint)
        }
        ArrowPreference(stringResource(if (invalid) Res.string.device_rebind else Res.string.device_unlock), summary = summary,
            enabled = invalid && available && !state.busy, onClick = { state.go(Page.ENABLE) })
        if (status != null) {
            ArrowPreference(stringResource(Res.string.device_remove), summary = stringResource(Res.string.device_keep_password), enabled = !state.busy,
                onClick = { state.disable(device) })
        }
    } else {
        SwitchPreference(configured && available, { if (it) state.go(Page.ENABLE) else state.disable(device) }, stringResource(Res.string.device_unlock),
            summary = stringResource(if (available) Res.string.device_unlock_hint else Res.string.device_lock_needed),
            enabled = available && !state.busy)
    }
}

@Composable
internal fun SettingsScreen(state: AuthixState, device: DeviceUnlock, host: TransferHost) {
    val mode = state.protection ?: return
    val scene = LocalPageBackdrop.current
    val shaders = isRuntimeShaderSupported()
    Form(
        stringResource(Res.string.settings),
        maxWidth = 840.dp,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 12.dp),
    ) {
        PreferenceGroup(stringResource(Res.string.security)) {
            if (mode == Protection.AUTOMATIC) {
                ArrowPreference(stringResource(Res.string.enable_app_lock), summary = stringResource(Res.string.lock_off_hint), onClick = { state.go(Page.LOCK_SETUP) })
            } else {
                if (mode.hasPassword) {
                    DevicePreference(state, device, mode.hasDevice)
                }
                ArrowPreference(stringResource(if (mode.hasPassword) Res.string.change_password else Res.string.add_password),
                    summary = stringResource(if (mode.hasPassword) Res.string.change_password_summary else Res.string.add_password_hint),
                    onClick = { state.go(Page.PASSWORD) }, enabled = !state.busy)
                SwitchPreference(state.autoPrompt, state::changeAutoPrompt, stringResource(Res.string.auto_prompt),
                    summary = stringResource(Res.string.auto_prompt_hint))
                GlassDropdownPreference(
                    title = stringResource(Res.string.lock_delay),
                    summary = stringResource(Res.string.lock_delay_hint),
                    items = delayLabels.map { stringResource(it) },
                    selectedIndex = delays.indexOf(state.timeout).coerceAtLeast(0),
                    backdrop = scene,
                    onSelectedIndexChange = { state.setLockDelay(delays[it]) },
                )
                ArrowPreference(stringResource(Res.string.disable_app_lock), summary = stringResource(Res.string.disable_app_lock_hint),
                    onClick = { state.go(Page.REMOVE_LOCK) }, enabled = !state.busy)
            }
            SwitchPreference(state.allowScreenshots, state::changeAllowScreenshots, stringResource(Res.string.allow_screenshots),
                summary = stringResource(Res.string.allow_screenshots_hint))
            SwitchPreference(state.showEditSecret, state::changeShowEditSecret, stringResource(Res.string.show_edit_secret),
                summary = stringResource(Res.string.show_edit_secret_hint))
        }
        PreferenceGroup(stringResource(Res.string.data_management)) {
            ArrowPreference(stringResource(Res.string.import_backup), summary = stringResource(Res.string.import_backup_hint), onClick = host::openBackup,
                enabled = !state.busy && state.progress == null)
            ArrowPreference(stringResource(Res.string.encrypted_backup), summary = stringResource(Res.string.encrypted_backup_hint), onClick = { state.go(Page.BACKUP_START) }, enabled = !state.busy)
            ArrowPreference(stringResource(Res.string.account_file_import), summary = stringResource(Res.string.account_file_import_hint),
                onClick = host::openAccounts, enabled = !state.busy && state.progress == null)
            ArrowPreference(stringResource(Res.string.account_file_export), summary = stringResource(Res.string.account_file_export_hint),
                onClick = { state.go(Page.EXPORT_START) }, enabled = !state.busy && state.accounts.isNotEmpty())
        }
        val error = state.error
        if (state.onSettings && error != null) {
            val notice = remember { BringIntoViewRequester() }
            ErrorBanner(error, Modifier.bringIntoViewRequester(notice)) { state.error = null }
            LaunchedEffect(error) { notice.bringIntoView() }
        }
        PreferenceGroup(stringResource(Res.string.general)) {
            SwitchPreference(state.showNextCode, state::changeShowNextCode, stringResource(Res.string.show_next_code),
                summary = stringResource(Res.string.show_next_code_hint))
            SwitchPreference(state.crossAxisInterception, state::changeCrossAxisInterception, stringResource(Res.string.cross_axis_interception),
                summary = stringResource(Res.string.cross_axis_interception_hint))
        }
        PreferenceGroup(stringResource(Res.string.appearance)) {
            GlassDropdownPreference(
                title = stringResource(Res.string.theme_mode), items = modes.map { stringResource(it) }, selectedIndex = state.appearance.ordinal,
                onSelectedIndexChange = { state.theme(Appearance.entries[it]) }, backdrop = scene,
            )
            val unavailable = if (shaders) null else stringResource(Res.string.effect_unavailable)
            SwitchPreference(scene != null, state::changeBlur, stringResource(Res.string.background_blur), summary = unavailable, enabled = shaders)
            SwitchPreference(isSquircleEnabled(), state::changeCorners, stringResource(Res.string.smooth_corners), summary = unavailable, enabled = shaders)
        }
    }
}

@Composable
internal fun SecurityScreen(page: Page, state: AuthixState, device: DeviceUnlock) {
    val mode = state.protection ?: return
    if (page == Page.REMOVE_LOCK) {
        Form(stringResource(Res.string.disable_app_lock), state::back) {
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
    Form(title, state::back) {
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
            if (mode.hasPassword) SecretInput(
                stringResource(Res.string.password_current),
                current,
                !state.busy,
                imeAction = if (enable) ImeAction.Done else ImeAction.Next,
            )
            if (!enable) {
                SecretInput(stringResource(Res.string.password_new), new, !state.busy, imeAction = ImeAction.Next)
                SecretInput(stringResource(Res.string.password_confirm), confirm, !state.busy, imeAction = ImeAction.Done)
            }
        }
        ErrorBanner(state.error)
        Primary(stringResource(if (enable || !mode.hasPassword) Res.string.verify_continue else Res.string.password_save), state.busy) {
            val old = current.text.toString()
            if (mode.hasPassword && old.isEmpty()) state.error = Res.string.password_current_required
            else if (enable) state.enable(old, device)
            else {
                val value = new.text.toString()
                state.error = passwordError(value, confirm.text.toString())
                if (state.error == null) state.changePassword(old, value, device)
            }
        }
    }
}
