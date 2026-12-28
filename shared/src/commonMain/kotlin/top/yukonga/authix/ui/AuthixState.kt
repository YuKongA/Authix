package top.yukonga.authix.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.accounts.AccountCodec
import top.yukonga.authix.accounts.AccountRepository
import top.yukonga.authix.accounts.InvalidAccounts
import top.yukonga.authix.accounts.currentCode
import top.yukonga.authix.otp.OtpAuthUri
import top.yukonga.authix.security.DeviceFailure
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.security.LockSession
import top.yukonga.authix.transfer.BackupInput
import top.yukonga.authix.transfer.BackupOutput
import top.yukonga.authix.transfer.ImageInput
import top.yukonga.authix.transfer.ImportPreview
import top.yukonga.authix.transfer.QrMatrix
import top.yukonga.authix.transfer.SelectedFile
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.transfer.backup.BackupV1
import top.yukonga.authix.transfer.google.MigrationBatch
import top.yukonga.authix.transfer.google.MigrationResult
import top.yukonga.authix.vault.VaultException
import top.yukonga.authix.vault.VaultStore
import kotlin.time.Clock

internal enum class Page {
    LOADING, CREATE, LOCKED, HOME, EDIT, REORDER, SETTINGS, ENABLE, PASSWORD,
    CAMERA, IMPORT, QR_AUTH, QR,
    RESTORE, NEW_MASTER, BACKUP_START, BACKUP_AUTH, BACKUP_PASSWORD, BACKUP_DONE,
}

class AuthixState(
    private val scope: CoroutineScope,
    private val store: VaultStore,
    elapsed: () -> Long,
    private val prefs: Preferences,
    private val clipboard: CodeClipboard,
) {
    private val session = LockSession(elapsed)
    internal var page by mutableStateOf(Page.LOADING)
        private set
    internal var busy by mutableStateOf(false)
        private set
    internal var error by mutableStateOf<String?>(null)
    internal var quick by mutableStateOf(false)
        private set
    internal var visible by mutableStateOf(false)
        private set
    internal var timeout by mutableStateOf(prefs.lockDelay)
        private set
    var appearance by mutableStateOf(prefs.appearance)
        private set
    internal var accounts by mutableStateOf<List<Account>>(emptyList())
        private set
    internal var editing by mutableStateOf<String?>(null)
        private set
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

    fun start() = perform {
        if (store.exists()) {
            go(Page.LOCKED)
            quick = store.hasDevice()
        } else go(Page.CREATE)
    }

    internal fun go(next: Page) {
        if ((page == Page.IMPORT || page == Page.NEW_MASTER) && next != Page.NEW_MASTER && next != Page.IMPORT) {
            preview?.release(accounts)
            preview = null
            creatingFromBackup = false
        }
        if (page == Page.QR && next != page) {
            qr?.clear()
            qr = null
        }
        page = next
        error = null
    }

    fun canGoBack() = when (page) {
        Page.LOADING, Page.CREATE, Page.LOCKED, Page.HOME -> false
        else -> true
    }

    fun back() {
        if (busy || !canGoBack()) return
        go(when (page) {
            Page.ENABLE, Page.PASSWORD, Page.BACKUP_START, Page.BACKUP_DONE -> Page.SETTINGS
            Page.BACKUP_AUTH, Page.BACKUP_PASSWORD -> {
                discardFile()
                Page.SETTINGS
            }
            Page.NEW_MASTER -> Page.IMPORT
            Page.RESTORE, Page.IMPORT -> {
                discardFile()
                if (creatingFromBackup) Page.CREATE else Page.HOME
            }
            Page.QR_AUTH, Page.QR -> Page.EDIT
            else -> Page.HOME
        })
    }

    fun hide() {
        visible = false
        if (page == Page.QR) go(Page.EDIT)
        if (page == Page.BACKUP_PASSWORD) {
            backupGrant = null
            go(Page.BACKUP_AUTH)
        }
    }

    fun leave() {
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
        if (session.resume()) lock()
        visible = true
    }

    fun dispose() {
        accounts.forEach(Account::clear)
        accounts = emptyList()
        editing = null
        discardFile()
        creatingFromBackup = false
        cancelBatch()
        preview?.release()
        preview = null
        qr?.clear()
        qr = null
    }

    fun lock() {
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
            go(if (store.exists()) Page.LOCKED else Page.CREATE)
            quick = store.hasDevice()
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
                error = failure.description
            } catch (failure: InvalidAccounts) {
                error = when (failure.reason) {
                    InvalidAccounts.Reason.COUNT -> "保险库最多保存 ${AccountCodec.MAX_COUNT} 个账户。请减少导入数量或先整理已有账户。"
                    InvalidAccounts.Reason.SIZE -> "账户数据超过保险库容量。请减少导入数量或缩短账户信息后重试。"
                    InvalidAccounts.Reason.FORMAT -> "账户数据格式无效。请检查数据来源，或在新设备上从有效的加密备份还原。"
                }
            } catch (failure: DeviceFailure) {
                error = failure.problem.description
            } catch (failure: VaultException) {
                error = when (failure.reason) {
                    VaultException.Reason.INVALID -> "主密码不正确或保险库已损坏，请检查后重试。"
                    VaultException.Reason.STORAGE -> "无法读写保险库，请检查可用空间后重试。"
                    VaultException.Reason.LOCKED -> "保险库已锁定，请重新解锁。"
                    VaultException.Reason.STALE, VaultException.Reason.EXISTS -> "保险库已更改，请重新打开。"
                }
            } finally {
                if (current == generation) busy = false
            }
        }
    }

    internal fun create(password: String) = perform {
        repository.save(emptyList(), newPassword = password)
        go(Page.HOME)
    }

    internal fun unlock(password: String, device: DeviceUnlock?) = perform {
        val bytes = if (device == null) store.unlock(password) else store.unlockWithDevice(device)
        try {
            accounts = repository.read(bytes)
            go(Page.HOME)
        } catch (invalid: InvalidAccounts) {
            store.lock()
            throw invalid
        }
    }

    internal fun edit(id: String?) {
        editing = id
        go(Page.EDIT)
    }

    internal fun update(next: List<Account>) = perform {
        repository.save(next)
        val retained = next.toHashSet()
        accounts.forEach { if (it !in retained) it.clear() }
        accounts = next
        go(Page.HOME)
    }

    internal fun copy(account: Account) = perform {
        val code = withContext(Dispatchers.Default) { account.currentCode { Clock.System.now().toEpochMilliseconds() } }
        if (visible && page == Page.HOME && account in accounts) clipboard.copy(code)
    }

    fun permission(request: Long, granted: Boolean) {
        if (request != generation || page != Page.HOME) return
        if (granted) go(Page.CAMERA) else error = "未授权相机。可以从图片识别，或手动输入密钥。"
    }

    fun cameraFailed() {
        if (page != Page.CAMERA) return
        go(Page.HOME)
        error = "无法打开相机，请从图片识别或手动输入。"
    }

    fun scanned(value: String) {
        if (page != Page.CAMERA || !visible) return
        go(Page.HOME)
        acceptCode(value)
    }

    private var input: BackupInput? = null
    private var destination: BackupOutput? = null
    private var creatingFromBackup = false
    private var backupGrant: LockSession.Challenge? = null
    private var image: ImageInput? = null
    internal var fileWaiting by mutableStateOf(false)
        private set

    private fun discardFile() {
        destination = null
        input = null
        image = null
        fileWaiting = false
        backupGrant = null
    }

    fun selectedFile(request: Long, file: SelectedFile) {
        if (busy && page != Page.LOADING) return
        if (request == generation && page !in listOf(Page.CREATE, Page.HOME, Page.SETTINGS, Page.BACKUP_START)) return
        val lockedWhileChoosing = request != generation
        if (lockedWhileChoosing && page != Page.LOCKED && page != Page.LOADING && page != Page.CREATE) return
        discardFile()
        when (file) {
            is BackupInput -> input = file
            is BackupOutput -> destination = file
            is ImageInput -> image = file
        }
        // A picker may outlive auto-lock. Keep only its document handle, never an
        // authorization or decoded result; require fresh unlock and explicit consent.
        fileWaiting = true
        if (!lockedWhileChoosing) continueFile()
    }

    internal fun cancelFile() = discardFile()

    internal fun continueFile() {
        if (!fileWaiting || busy) return
        val selectedImage = image
        fileWaiting = false
        when {
            selectedImage != null && page == Page.HOME -> {
                image = null
                perform { acceptCode(selectedImage.read()) }
            }
            input != null -> {
                creatingFromBackup = page == Page.CREATE
                go(Page.RESTORE)
            }
            destination != null && page != Page.CREATE -> go(Page.BACKUP_AUTH)
            else -> discardFile()
        }
    }

    internal fun restore(password: String) = perform {
        val source = input ?: throw TransferFailure("请重新选择备份文件。")
        val data = source.read()
        val items = try {
            BackupV1.decode(data, password)
        } finally {
            data.fill(0)
        }
        input = null
        preview = ImportPreview("Authix 加密备份", accounts, items, freshRestore = creatingFromBackup)
        go(Page.IMPORT)
    }

    internal fun createRestored(password: String) = perform {
        val current = preview ?: throw TransferFailure("请重新预览备份。")
        if (!current.freshRestore) throw TransferFailure("请重新预览备份。")
        val restored = current.rows.map { it.account }
        repository.save(restored, newPassword = password)
        accounts = restored
        creatingFromBackup = false
        go(Page.HOME)
    }

    internal fun authorizeBackup(password: String, device: DeviceUnlock?) = perform {
        val challenge = session.challenge("backup")
        if (device == null) store.verify(password) else store.verifyWithDevice(device)
        if (!visible || page != Page.BACKUP_AUTH || destination == null) throw TransferFailure("请回到应用重新验证。")
        backupGrant = challenge
        go(Page.BACKUP_PASSWORD)
    }

    internal fun writeBackup(password: String) = perform {
        val target = destination ?: throw TransferFailure("请重新选择保存位置。")
        val grant = backupGrant
        backupGrant = null
        val snapshot = accounts
        try {
            val data = BackupV1.encode(snapshot, password)
            if (grant == null || !visible || page != Page.BACKUP_PASSWORD || snapshot !== accounts ||
                !session.consume(grant, "backup")) throw TransferFailure("授权已过期，请重新验证。")
            target.write(data)
            destination = null
            go(Page.BACKUP_DONE)
        } catch (failure: TransferFailure) {
            destination = null
            go(Page.BACKUP_START)
            throw failure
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
                        preview = ImportPreview("Google Authenticator", accounts, result.accounts, result.rejected)
                        go(Page.IMPORT)
                    }
                }
            } catch (failure: TransferFailure) {
                error = failure.description
            }
            return
        }
        if (progress != null) {
            error = "正在接收 Google 迁移码。请扫描同一批次，或先取消本次迁移。"
            return
        }
        try {
            val item = Account(OtpAuthUri.parse(value))
            preview = ImportPreview("标准二维码", accounts, listOf(item))
            go(Page.IMPORT)
        } catch (invalid: IllegalArgumentException) {
            error = invalid.message
        }
    }

    internal fun confirmImport(selected: Set<String>) {
        val current = preview ?: return
        if (current.freshRestore) return go(Page.NEW_MASTER)
        try {
            update(current.merge(accounts, selected))
        } catch (failure: TransferFailure) {
            error = failure.description
        }
    }

    internal fun exportQr(password: String, device: DeviceUnlock?, host: TransferHost) = perform {
        val target = accounts.single { it.id == editing }
        val purpose = "qr:${target.id}"
        val challenge = session.challenge(purpose)
        if (device == null) store.verify(password) else store.verifyWithDevice(device)
        val value = try {
            OtpAuthUri.encode(target.otp)
        } catch (_: IllegalArgumentException) {
            throw TransferFailure("无法无损导出此账户，请改用加密备份。")
        }
        val result = host.encode(value)
        if (!visible || page != Page.QR_AUTH || editing != target.id || !session.consume(challenge, purpose)) {
            result.clear()
            throw TransferFailure("验证已过期，请重新验证。")
        }
        qr = result
        go(Page.QR)
    }

    internal fun setLockDelay(delay: Long) {
        timeout = delay
        prefs.lockDelay = delay
    }

    internal fun theme(mode: Appearance) {
        appearance = mode
        prefs.appearance = mode
    }

    internal fun enable(password: String, device: DeviceUnlock) = perform {
        store.enableDevice(password, device)
        quick = true
        go(Page.SETTINGS)
    }

    internal fun disable(device: DeviceUnlock) = perform {
        store.disableDevice()
        quick = false
        device.removeKey()
    }

    internal fun changePassword(old: String, new: String) = perform {
        store.changePassword(old, new)
        go(Page.SETTINGS)
    }
}
