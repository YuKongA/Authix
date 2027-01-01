package top.yukonga.authix.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.accounts.AccountRepository
import top.yukonga.authix.accounts.InvalidAccounts
import top.yukonga.authix.accounts.currentCode
import top.yukonga.authix.accounts.move
import top.yukonga.authix.icons.IconPack
import top.yukonga.authix.icons.IconPackParser
import top.yukonga.authix.icons.IconPackStorage
import top.yukonga.authix.icons.NoopIconPackStorage
import top.yukonga.authix.icons.readZipEntries
import top.yukonga.authix.otp.InputFailure
import top.yukonga.authix.otp.OtpAuthUri
import top.yukonga.authix.resources.Res
import top.yukonga.authix.resources.camera_failed
import top.yukonga.authix.resources.camera_permission
import top.yukonga.authix.resources.device_cancelled
import top.yukonga.authix.resources.device_key_lost
import top.yukonga.authix.resources.device_key_recoverable
import top.yukonga.authix.resources.device_lock_needed
import top.yukonga.authix.resources.device_lockout
import top.yukonga.authix.resources.device_service_error
import top.yukonga.authix.resources.device_setup_failed
import top.yukonga.authix.resources.migration_in_progress
import top.yukonga.authix.resources.vault_changed
import top.yukonga.authix.resources.vault_count_limit
import top.yukonga.authix.resources.vault_invalid
import top.yukonga.authix.resources.vault_invalid_records
import top.yukonga.authix.resources.vault_locked
import top.yukonga.authix.resources.vault_password_invalid
import top.yukonga.authix.resources.vault_size_limit
import top.yukonga.authix.resources.vault_storage
import top.yukonga.authix.security.DeviceBinding
import top.yukonga.authix.security.DeviceFailure
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.security.LockSession
import top.yukonga.authix.transfer.AccountInput
import top.yukonga.authix.transfer.AccountOutput
import top.yukonga.authix.transfer.BackupInput
import top.yukonga.authix.transfer.BackupOutput
import top.yukonga.authix.transfer.IconPackInput
import top.yukonga.authix.transfer.ImageInput
import top.yukonga.authix.transfer.ImportPreview
import top.yukonga.authix.transfer.QrMatrix
import top.yukonga.authix.transfer.SelectedFile
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.transfer.backup.BackupV1
import top.yukonga.authix.transfer.google.MigrationBatch
import top.yukonga.authix.transfer.google.MigrationResult
import top.yukonga.authix.transfer.plain.AccountFiles
import top.yukonga.authix.transfer.plain.AccountFormat
import top.yukonga.authix.ui.transfer.messageResource
import top.yukonga.authix.vault.DeviceKey
import top.yukonga.authix.vault.Protection
import top.yukonga.authix.vault.VaultAccess
import top.yukonga.authix.vault.VaultException
import top.yukonga.authix.vault.VaultStore
import top.yukonga.miuix.kmp.nav.core.NavController
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import kotlin.time.Clock

// A system dialog may leave the activity on screen, but it never grants foreground access.
internal enum class AppDisplay { FOREGROUND, SYSTEM_OVERLAY, HIDDEN }

internal enum class HomeTab { ACCOUNTS, SETTINGS }

internal enum class Page : NavKey {
    LOADING,
    CREATE,
    LOCKED,
    HOME,
    EDIT,
    REORDER,
    ICON_PACKS,
    ENABLE,
    PASSWORD,
    CAMERA,
    IMPORT,
    QR_AUTH,
    QR,
    RESTORE,
    RESTORE_SETUP,
    LOCK_SETUP,
    REMOVE_LOCK,
    BACKUP_START,
    BACKUP_AUTH,
    BACKUP_PASSWORD,
    BACKUP_DONE,
    EXPORT_START,
    EXPORT_AUTH,
    EXPORT_DONE,
}

class AuthixState(
    private val scope: CoroutineScope,
    private val store: VaultStore,
    elapsed: () -> Long,
    private val prefs: Preferences,
    automaticKey: DeviceKey,
    private val iconPackStorage: IconPackStorage = NoopIconPackStorage,
    private val clipboard: CodeClipboard,
) {
    private val session = LockSession(elapsed)

    // The ViewModel owns this in-memory stack. Never restore an unlocked route from a Bundle.
    internal val navigation = NavController(navBackStackOf(Page.LOADING))
    internal val page: Page get() = navigation.backStack.last() as Page
    internal var tab by mutableStateOf(HomeTab.ACCOUNTS)
        private set
    internal val onAccounts get() = page == Page.HOME && tab == HomeTab.ACCOUNTS
    internal val onSettings get() = page == Page.HOME && tab == HomeTab.SETTINGS
    internal var blur by mutableStateOf(prefs.blur)
        private set
    internal var smoothCorners by mutableStateOf(prefs.smoothCorners)
        private set
    internal var crossAxisInterception by mutableStateOf(prefs.crossAxisInterception)
        private set
    var allowScreenshots by mutableStateOf(prefs.allowScreenshots)
        private set
    internal var showEditSecret by mutableStateOf(prefs.showEditSecret)
        private set
    internal var showNextCode by mutableStateOf(prefs.showNextCode)
        private set
    internal var showIcons by mutableStateOf(prefs.showIcons)
        private set
    internal var iconPacks by mutableStateOf<List<IconPack>>(emptyList())
        private set
    private var iconPacksLoaded = false
    private var iconPackJob: Job? = null
    internal var tapToCopy by mutableStateOf(prefs.tapToCopy)
        private set
    internal var busy by mutableStateOf(false)
        private set
    internal var error by mutableStateOf<StringResource?>(null)
    internal val automatic = VaultAccess.Automatic(automaticKey)
    internal var protection by mutableStateOf<Protection?>(null)
        private set
    internal var binding by mutableStateOf<DeviceBinding?>(null)
        private set
    private var resumed = false
    internal var display by mutableStateOf(AppDisplay.HIDDEN)
        private set

    // A device prompt can take focus without pausing the activity. Its successful result is still valid.
    internal val visible get() = resumed && display != AppDisplay.HIDDEN
    internal var autoPrompt by mutableStateOf(prefs.autoPrompt)
        private set
    private var enteringForeground = true
    internal var unlockPromptPending by mutableStateOf(false)
        private set
    internal var timeout by mutableStateOf(prefs.lockDelay)
        private set
    var appearance by mutableStateOf(prefs.appearance)
        private set
    internal var accounts by mutableStateOf<List<Account>>(emptyList())
        private set
    internal var draft by mutableStateOf<AccountDraft?>(null)
        private set
    internal var order by mutableStateOf<List<Account>>(emptyList())
        private set
    internal var conflicts by mutableStateOf<Set<String>>(emptySet())
        private set
    internal var selectedGroup by mutableStateOf<String?>(null)
        private set
    private val editing get() = draft?.original?.id
    private val repository = AccountRepository(store)
    private var work: Job? = null
    private var timer: Job? = null
    private var generation = 0L
    val epoch: Long get() = generation
    private val batch = MigrationBatch()
    internal var progress by mutableStateOf<MigrationResult.Progress?>(null)
        private set
    internal var preview by mutableStateOf<ImportPreview?>(null)
        private set
    internal var qr by mutableStateOf<QrMatrix?>(null)
        private set

    fun start() {
        if (showIcons) ensureIconPacksLoaded()
        perform { loadGate() }
    }

    private fun ensureIconPacksLoaded() {
        if (iconPacksLoaded || iconPackJob?.isActive == true) return
        iconPackJob = scope.launch {
            val loaded = try {
                val rawPacks = iconPackStorage.loadAll()
                withContext(Dispatchers.Default) {
                    val result = ArrayList<IconPack>(rawPacks.size)
                    val seen = HashSet<String>()
                    for (data in rawPacks) {
                        val parsed = try {
                            IconPackParser.parse(readZipEntries(data))
                        } catch (_: Exception) {
                            continue
                        }
                        if (seen.add(parsed.metadata.uuid)) result.add(parsed)
                    }
                    result
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
            iconPacks = loaded
            iconPacksLoaded = true
        }
    }

    private suspend fun loadGate() {
        binding = null
        protection = store.protection()
        when {
            protection == null -> go(Page.CREATE)
            protection == Protection.AUTOMATIC && display == AppDisplay.FOREGROUND -> open(automatic)
            else -> go(Page.LOCKED)
        }
    }

    internal fun selectTab(next: HomeTab) {
        if (page != Page.HOME || tab == next) return
        tab = next
        error = null
    }

    internal fun go(next: Page) {
        if (page == next) return
        val previous = page
        val stack = navigation.backStack
        if (next == Page.REORDER) order = accounts
        when {
            next in stack -> navigation.popUntil { it == next }

            next == Page.LOADING || next == Page.LOCKED || next == Page.CREATE || next == Page.HOME -> {
                navigation.popUntil { it == stack.first() }
                navigation.replace(next)
            }

            (previous == Page.RESTORE && next == Page.IMPORT) ||
                (previous == Page.QR_AUTH && next == Page.QR) -> navigation.replace(next)

            // Backup occupies one stack entry. A write can finish after hide() returns to authorization.
            previous == Page.BACKUP_START || previous == Page.BACKUP_AUTH ||
                previous == Page.BACKUP_PASSWORD || previous == Page.EXPORT_START ||
                previous == Page.EXPORT_AUTH -> navigation.replace(next)

            else -> navigation.push(next)
        }
        releasePage(previous)
    }

    private fun releasePage(previous: Page) {
        if (previous == Page.EDIT && Page.EDIT !in navigation.backStack) discardDraft()
        if (previous == Page.REORDER) order = emptyList()
        if (previous == Page.IMPORT || previous == Page.RESTORE_SETUP) {
            if (page != Page.IMPORT && page != Page.RESTORE_SETUP) {
                preview?.release(accounts)
                preview = null
                conflicts = emptySet()
                creatingFromBackup = false
            }
        }
        if (previous == Page.QR) {
            qr?.clear()
            qr = null
        }
        error = null
    }

    internal fun back() {
        if (busy) return
        val previous = page
        if (!navigation.pop()) return
        when (previous) {
            Page.RESTORE, Page.IMPORT, Page.BACKUP_AUTH, Page.BACKUP_PASSWORD, Page.EXPORT_AUTH -> discardFile()
            else -> Unit
        }
        releasePage(previous)
    }

    fun windowFocusChanged(focused: Boolean, systemUi: Boolean) {
        if (!resumed) return
        display = when {
            focused -> AppDisplay.FOREGROUND
            systemUi -> AppDisplay.SYSTEM_OVERLAY
            else -> AppDisplay.FOREGROUND
        }
        if (focused) {
            openAutomaticIfNeeded()
        } else if (!systemUi) {
            // Focus loss (e.g. notification shade) stays visible; close high-sensitivity export pages.
            session.invalidate()
            closeSensitivePages()
        }
    }

    fun hide(systemUi: Boolean = false) {
        resumed = false
        display = if (systemUi) AppDisplay.SYSTEM_OVERLAY else AppDisplay.HIDDEN
        closeSensitivePages()
    }

    private fun closeSensitivePages() {
        if (page == Page.QR) go(Page.EDIT)
        if (page == Page.BACKUP_PASSWORD) {
            backupGrant = null
            go(Page.BACKUP_AUTH)
        }
    }

    fun leave(devicePromptActive: Boolean = false) {
        resumed = false
        display = AppDisplay.HIDDEN
        // Only a system prompt can cover the gate. An interrupted password check still needs a new prompt.
        enteringForeground = page != Page.LOCKED || !devicePromptActive
        session.leave(timeout)
        if (timeout == 0L) return lock()
        timer?.cancel()
        timer = scope.launch {
            delay(timeout)
            if (session.expired()) lock()
        }
    }

    fun resume() {
        timer?.cancel()
        resumed = true
        display = AppDisplay.FOREGROUND
        if (session.resume()) lock() else openAutomaticIfNeeded()
        if (enteringForeground) {
            enteringForeground = false
            unlockPromptPending = autoPrompt && (page == Page.LOADING || page == Page.LOCKED)
        }
    }

    private fun openAutomaticIfNeeded() {
        if (page == Page.LOCKED && protection == Protection.AUTOMATIC && error == null) unlock(automatic)
    }

    internal fun takeUnlockPrompt(): Boolean {
        if (!unlockPromptPending || !visible || busy || page != Page.LOCKED) return false
        unlockPromptPending = false
        return true
    }

    fun dispose() {
        accounts.forEach(Account::clear)
        accounts = emptyList()
        discardDraft()
        selectedGroup = null
        tab = HomeTab.ACCOUNTS
        order = emptyList()
        conflicts = emptySet()
        discardFile()
        creatingFromBackup = false
        cancelBatch()
        preview?.release()
        preview = null
        qr?.clear()
        qr = null
    }

    fun lock() {
        if (display != AppDisplay.FOREGROUND) display = AppDisplay.HIDDEN
        unlockPromptPending = false
        generation++
        session.invalidate()
        timer?.cancel()
        // Stop a write before wiping arrays it may be serializing on the worker dispatcher.
        work?.cancel()
        dispose()
        busy = false
        go(Page.LOADING)
        perform {
            store.lock()
            loadGate()
        }
    }

    private fun perform(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        val current = generation
        work = scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: TransferFailure) {
                if (current != generation) return@launch
                error = failure.reason.messageResource
            } catch (failure: InvalidAccounts) {
                error = when (failure.reason) {
                    InvalidAccounts.Reason.COUNT -> Res.string.vault_count_limit
                    InvalidAccounts.Reason.SIZE -> Res.string.vault_size_limit
                    InvalidAccounts.Reason.FORMAT -> Res.string.vault_invalid_records
                }
            } catch (failure: DeviceFailure) {
                if (current != generation) return@launch
                if (failure.problem == DeviceFailure.Problem.INVALIDATED && protection?.hasDevice == true) {
                    binding = DeviceBinding.INVALIDATED
                }
                error = when (failure.problem) {
                    DeviceFailure.Problem.NO_LOCK -> Res.string.device_lock_needed

                    DeviceFailure.Problem.CANCELLED -> Res.string.device_cancelled

                    DeviceFailure.Problem.LOCKOUT -> Res.string.device_lockout

                    DeviceFailure.Problem.INVALIDATED -> when (page) {
                        Page.CREATE, Page.RESTORE_SETUP, Page.LOCK_SETUP, Page.ENABLE -> Res.string.device_setup_failed
                        else -> if (protection == Protection.COMBINED) Res.string.device_key_recoverable else Res.string.device_key_lost
                    }

                    DeviceFailure.Problem.UNAVAILABLE -> Res.string.device_service_error
                }
            } catch (failure: VaultException) {
                error = when (failure.reason) {
                    VaultException.Reason.INVALID -> if (protection?.hasPassword == true) {
                        Res.string.vault_password_invalid
                    } else {
                        Res.string.vault_invalid
                    }

                    VaultException.Reason.STORAGE -> Res.string.vault_storage

                    VaultException.Reason.LOCKED -> Res.string.vault_locked

                    VaultException.Reason.STALE, VaultException.Reason.EXISTS -> Res.string.vault_changed
                }
            } finally {
                if (current == generation) busy = false
            }
        }
    }

    internal fun setup(access: VaultAccess) = perform {
        if (page == Page.CREATE && fileWaiting) return@perform
        when (page) {
            Page.CREATE, Page.RESTORE_SETUP -> {
                val initial = if (page == Page.CREATE) {
                    emptyList()
                } else {
                    val current = preview?.takeIf { it.canRestore } ?: throw TransferFailure(TransferFailure.Reason.PREVIEW_REQUIRED)
                    current.rows.map { it.account }
                }
                repository.save(initial, createWith = access)
                protection = access.protection
                accounts = initial
                go(Page.HOME)
            }

            Page.LOCK_SETUP -> {
                store.changeLock(automatic, access)
                protection = access.protection
                go(Page.HOME)
            }

            else -> return@perform
        }
    }

    internal fun unlock(access: VaultAccess) = perform {
        unlockPromptPending = false
        open(access)
    }

    private suspend fun open(access: VaultAccess) {
        val bytes = store.unlock(access)
        try {
            accounts = repository.read(bytes)
            go(Page.HOME)
        } catch (invalid: InvalidAccounts) {
            store.lock()
            throw invalid
        }
        resumePendingImport()
    }

    private suspend fun resumePendingImport() {
        if (!fileWaiting) return
        when (val file = document) {
            is AccountInput -> {
                fileWaiting = false
                document = null
                decodeAccounts(file)
            }

            is ImageInput -> {
                fileWaiting = false
                document = null
                acceptCode(file.read())
            }

            is BackupInput -> {
                fileWaiting = false
                creatingFromBackup = false
                go(Page.RESTORE)
            }

            else -> Unit
        }
    }

    private fun discardDraft() {
        draft?.clear()
        draft = null
    }

    internal fun edit(id: String?) {
        if (busy || !onAccounts) return
        val original = if (id == null) null else accounts.firstOrNull { it.id == id } ?: return
        draft = AccountDraft(original, revealSecret = showEditSecret)
        go(Page.EDIT)
    }

    internal fun selectGroup(group: String?) {
        selectedGroup = group
    }

    internal fun moveAccount(id: String, to: Int): Boolean {
        if (busy || page != Page.REORDER || to !in order.indices) return false
        val from = order.indexOfFirst { it.id == id }
        if (from < 0 || from == to) return false
        order = order.move(from, to)
        return true
    }

    internal fun keepConflict(id: String, keep: Boolean) {
        if (busy || page != Page.IMPORT) return
        conflicts = if (keep) conflicts + id else conflicts - id
    }

    internal fun update(next: List<Account>) = perform {
        repository.save(next)
        val retained = next.toHashSet()
        accounts.forEach { if (it !in retained) it.clear() }
        accounts = next
        tab = HomeTab.ACCOUNTS
        if (selectedGroup != null && next.none { it.group == selectedGroup }) selectedGroup = null
        go(Page.HOME)
    }

    internal fun copy(account: Account) {
        if (!tapToCopy) return
        perform {
            val code = withContext(Dispatchers.Default) { account.currentCode { Clock.System.now().toEpochMilliseconds() } }
            if (visible && onAccounts && tapToCopy && account in accounts) clipboard.copy(code)
        }
    }

    fun permission(request: Long, granted: Boolean) {
        if (request != generation || !onAccounts) return
        if (granted) go(Page.CAMERA) else error = Res.string.camera_permission
    }

    fun cameraFailed() {
        if (page != Page.CAMERA) return
        go(Page.HOME)
        error = Res.string.camera_failed
    }

    fun scanned(value: String) {
        if (page != Page.CAMERA || !visible) return
        go(Page.HOME)
        acceptCode(value)
    }

    private var document: SelectedFile? = null
    private var creatingFromBackup = false
    private var backupGrant: LockSession.Challenge? = null
    internal val exportFormat get() = (document as? AccountOutput)?.format
    internal val waitingForAccounts get() = document is AccountInput
    internal var fileWaiting by mutableStateOf(false)
        private set

    private fun discardFile() {
        document = null
        fileWaiting = false
        backupGrant = null
    }

    fun selectedFile(request: Long, file: SelectedFile) {
        if (busy && page != Page.LOADING) return
        val lockedWhileChoosing = request != generation
        val expected = if (lockedWhileChoosing) {
            page == Page.LOCKED || page == Page.LOADING || page == Page.CREATE
        } else {
            when (file) {
                is ImageInput -> onAccounts
                is IconPackInput -> onSettings || page == Page.ICON_PACKS
                is AccountInput, is BackupInput -> page == Page.CREATE || page == Page.HOME
                is AccountOutput -> page == Page.EXPORT_START
                is BackupOutput -> page == Page.BACKUP_START
            }
        }
        if (!expected) return
        discardFile()
        document = file
        // A picker may outlive auto-lock. Keep only its document handle, never an
        // authorization or decoded result; require fresh unlock and explicit consent.
        fileWaiting = true
        if (!lockedWhileChoosing) continueFile()
    }

    internal fun cancelFile() = discardFile()

    internal fun continueFile() {
        if (!fileWaiting || busy) return
        fileWaiting = false
        when (val file = document) {
            is ImageInput -> {
                document = null
                if (onAccounts) perform { acceptCode(file.read()) }
            }

            is AccountInput -> {
                document = null
                importAccounts(file)
            }

            is IconPackInput -> {
                document = null
                if (page == Page.HOME || page == Page.ICON_PACKS) importIconPack(file)
            }

            is BackupInput -> {
                creatingFromBackup = page == Page.CREATE
                go(Page.RESTORE)
            }

            is BackupOutput -> if (page == Page.CREATE) discardFile() else go(Page.BACKUP_AUTH)

            is AccountOutput -> if (accounts.isEmpty()) discardFile() else go(Page.EXPORT_AUTH)

            null -> Unit
        }
    }

    private fun importIconPack(file: IconPackInput) = perform {
        ensureIconPacksLoaded()
        iconPackJob?.join()
        val data = file.read()
        val parsed = withContext(Dispatchers.Default) {
            IconPackParser.parse(readZipEntries(data))
        }
        val current = iconPacks
        val existingIndex = current.indexOfFirst { it.metadata.uuid == parsed.metadata.uuid }
        val updated = if (existingIndex >= 0) {
            current.toMutableList().apply { this[existingIndex] = parsed }
        } else {
            current + parsed
        }
        iconPackStorage.save(parsed.metadata.uuid, data, updated.map { it.metadata.uuid })
        iconPacks = updated
        iconPacksLoaded = true
    }

    internal fun moveIconPack(uuid: String, delta: Int) {
        if (busy) return
        val current = iconPacks
        val from = current.indexOfFirst { it.metadata.uuid == uuid }
        val to = from + delta
        if (from < 0 || to !in current.indices) return
        val updated = current.toMutableList().apply {
            val item = removeAt(from)
            add(to, item)
        }
        iconPacks = updated
        val orderedIds = updated.map { it.metadata.uuid }
        val previous = iconPackJob
        iconPackJob = scope.launch {
            previous?.join()
            try {
                iconPackStorage.saveOrder(orderedIds)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: TransferFailure) {
                error = failure.reason.messageResource
            } catch (_: Exception) {
                error = TransferFailure.Reason.FILE_WRITE_DENIED.messageResource
            }
        }
    }

    internal fun removeIconPack(uuid: String) {
        if (busy) return
        val current = iconPacks
        val updated = current.filterNot { it.metadata.uuid == uuid }
        if (updated.size == current.size) return
        iconPacks = updated
        iconPacksLoaded = true
        val orderedIds = updated.map { it.metadata.uuid }
        val previous = iconPackJob
        iconPackJob = scope.launch {
            previous?.join()
            try {
                iconPackStorage.remove(uuid, orderedIds)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: TransferFailure) {
                error = failure.reason.messageResource
            } catch (_: Exception) {
                error = TransferFailure.Reason.FILE_WRITE_DENIED.messageResource
            }
        }
    }

    private fun importAccounts(file: AccountInput) = perform { decodeAccounts(file) }

    private suspend fun decodeAccounts(file: AccountInput) {
        val fresh = page == Page.CREATE
        val data = file.read()
        try {
            val decoded = AccountFiles.decode(data)
            val source = when (decoded.format) {
                AccountFormat.JSON -> ImportPreview.Source.JSON
                AccountFormat.CSV -> ImportPreview.Source.CSV
                AccountFormat.TXT -> ImportPreview.Source.TXT
            }
            preview = ImportPreview(
                source,
                accounts,
                decoded.accounts,
                freshRestore = fresh,
                fileIssues = decoded.issues,
                skippedWithoutOtp = decoded.skipped,
            )
            go(Page.IMPORT)
        } finally {
            data.fill(0)
        }
    }

    internal fun exportAccounts(access: VaultAccess) = perform {
        val target = document as? AccountOutput ?: return@perform
        if (!visible || page != Page.EXPORT_AUTH) return@perform
        val snapshot = accounts
        val purpose = "export:${target.format}"
        val grant = session.challenge(purpose)
        store.verify(access)
        if (!visible || page != Page.EXPORT_AUTH) throw TransferFailure(TransferFailure.Reason.VERIFY_AGAIN)
        val data = AccountFiles.encode(target.format, snapshot)
        try {
            if (!visible || page != Page.EXPORT_AUTH || document !== target || snapshot !== accounts ||
                !session.consume(grant, purpose)
            ) {
                throw TransferFailure(TransferFailure.Reason.AUTH_EXPIRED)
            }
            writeFile(Page.EXPORT_START, Page.EXPORT_DONE) { target.write(data) }
        } finally {
            data.fill(0)
        }
    }

    private suspend inline fun writeFile(retry: Page, done: Page, write: () -> Unit) {
        // A provider may finish after lock() canceled this session. Never navigate in its successor.
        val failure = try {
            write()
            null
        } catch (error: TransferFailure) {
            error
        }
        currentCoroutineContext().ensureActive()
        discardFile()
        go(if (failure == null) done else retry)
        if (failure != null) throw failure
    }

    internal fun restore(password: String) = perform {
        val source = document as? BackupInput ?: throw TransferFailure(TransferFailure.Reason.SELECT_BACKUP)
        val data = source.read()
        val items = try {
            BackupV1.decode(data, password)
        } finally {
            data.fill(0)
        }
        document = null
        preview = ImportPreview(ImportPreview.Source.BACKUP, accounts, items, freshRestore = creatingFromBackup)
        go(Page.IMPORT)
    }

    internal fun authorizeBackup(access: VaultAccess) = perform {
        val challenge = session.challenge("backup")
        store.verify(access)
        if (!visible || page != Page.BACKUP_AUTH || document !is BackupOutput) throw TransferFailure(TransferFailure.Reason.VERIFY_AGAIN)
        backupGrant = challenge
        go(Page.BACKUP_PASSWORD)
    }

    internal fun writeBackup(password: String) = perform {
        val target = document as? BackupOutput ?: throw TransferFailure(TransferFailure.Reason.SELECT_DESTINATION)
        val grant = backupGrant
        backupGrant = null
        val snapshot = accounts
        writeFile(Page.BACKUP_START, Page.BACKUP_DONE) {
            val data = BackupV1.encode(snapshot, password)
            if (grant == null || !visible || page != Page.BACKUP_PASSWORD || snapshot !== accounts ||
                !session.consume(grant, "backup")
            ) {
                throw TransferFailure(TransferFailure.Reason.AUTH_EXPIRED)
            }
            target.write(data)
        }
    }

    internal fun cancelBatch() {
        batch.clear()
        progress = null
        error = null
    }

    private fun acceptCode(value: String) {
        if (value.startsWith("otpauth-migration:", ignoreCase = true)) {
            try {
                when (val result = batch.add(value)) {
                    is MigrationResult.Progress -> {
                        error = null
                        progress = result
                    }

                    is MigrationResult.Complete -> {
                        progress = null
                        preview = ImportPreview(ImportPreview.Source.GOOGLE, accounts, result.accounts, result.rejected)
                        go(Page.IMPORT)
                    }
                }
            } catch (failure: TransferFailure) {
                error = failure.reason.messageResource
            }
            return
        }
        if (progress != null) {
            error = Res.string.migration_in_progress
            return
        }
        try {
            val item = Account(OtpAuthUri.parse(value))
            preview = ImportPreview(ImportPreview.Source.QR, accounts, listOf(item))
            go(Page.IMPORT)
        } catch (invalid: InputFailure) {
            error = invalid.messageResource
        }
    }

    internal fun confirmImport() {
        if (busy || page != Page.IMPORT) return
        val current = preview ?: return
        if (current.freshRestore) {
            if (current.canRestore) go(Page.RESTORE_SETUP)
            return
        }
        try {
            update(current.merge(accounts, conflicts))
        } catch (failure: TransferFailure) {
            error = failure.reason.messageResource
        }
    }

    internal fun exportQr(access: VaultAccess, host: TransferHost) = perform {
        val target = accounts.single { it.id == editing }
        val purpose = "qr:${target.id}"
        val challenge = session.challenge(purpose)
        store.verify(access)
        val value = try {
            OtpAuthUri.encode(target.otp)
        } catch (_: IllegalArgumentException) {
            throw TransferFailure(TransferFailure.Reason.QR_EXPORT)
        }
        val result = host.encode(value)
        if (!visible || page != Page.QR_AUTH || editing != target.id || !session.consume(challenge, purpose)) {
            result.clear()
            throw TransferFailure(TransferFailure.Reason.AUTH_EXPIRED)
        }
        qr = result
        go(Page.QR)
    }

    internal fun changeAutoPrompt(enabled: Boolean) {
        autoPrompt = enabled
        prefs.autoPrompt = enabled
    }

    internal fun setLockDelay(delay: Long) {
        timeout = delay
        prefs.lockDelay = delay
    }

    internal fun changeBlur(enabled: Boolean) {
        blur = enabled
        prefs.blur = enabled
    }

    internal fun changeCorners(enabled: Boolean) {
        smoothCorners = enabled
        prefs.smoothCorners = enabled
    }

    internal fun changeCrossAxisInterception(enabled: Boolean) {
        crossAxisInterception = enabled
        prefs.crossAxisInterception = enabled
    }

    internal fun changeAllowScreenshots(enabled: Boolean) {
        allowScreenshots = enabled
        prefs.allowScreenshots = enabled
    }

    internal fun changeShowEditSecret(enabled: Boolean) {
        showEditSecret = enabled
        prefs.showEditSecret = enabled
    }

    internal fun changeShowNextCode(enabled: Boolean) {
        showNextCode = enabled
        prefs.showNextCode = enabled
    }

    internal fun changeShowIcons(enabled: Boolean) {
        showIcons = enabled
        prefs.showIcons = enabled
        if (enabled) ensureIconPacksLoaded()
    }

    internal fun changeTapToCopy(enabled: Boolean) {
        tapToCopy = enabled
        prefs.tapToCopy = enabled
    }

    internal fun theme(mode: Appearance) {
        appearance = mode
        prefs.appearance = mode
    }

    internal suspend fun checkDevice(device: DeviceUnlock) {
        if (protection?.hasDevice != true || binding == DeviceBinding.INVALIDATED) return
        binding = device.bindingStatus()
    }

    internal fun enable(password: String, device: DeviceUnlock) = perform {
        if (protection == Protection.COMBINED) {
            if (binding != DeviceBinding.INVALIDATED) return@perform
            store.rebindDevice(password, device)
        } else {
            store.enableDevice(password, device)
        }
        binding = DeviceBinding.READY
        protection = Protection.COMBINED
        go(Page.HOME)
    }

    internal fun disable(device: DeviceUnlock) = perform {
        store.disableDevice()
        binding = null
        protection = Protection.PASSWORD
        device.removeKey()
    }

    internal fun changePassword(old: String, new: String, device: DeviceUnlock) = perform {
        if (protection == Protection.DEVICE) {
            store.addPassword(device, new)
            protection = Protection.COMBINED
        } else {
            store.changePassword(old, new)
        }
        go(Page.HOME)
    }

    internal fun removeLock(current: VaultAccess, device: DeviceUnlock) = perform {
        val hadDevice = protection?.hasDevice == true
        store.changeLock(current, automatic)
        binding = null
        protection = Protection.AUTOMATIC
        go(Page.HOME)
        if (hadDevice) device.removeKey()
    }
}
