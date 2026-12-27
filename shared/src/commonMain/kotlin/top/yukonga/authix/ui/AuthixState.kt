package top.yukonga.authix.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.otp.OtpAuthUri
import top.yukonga.authix.transfer.ImportPreview
import top.yukonga.authix.transfer.google.MigrationBatch
import top.yukonga.authix.transfer.google.MigrationResult
import top.yukonga.authix.transfer.QrMatrix
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.accounts.AccountRepository
import top.yukonga.authix.accounts.InvalidAccounts
import top.yukonga.authix.accounts.currentCode
import kotlin.time.Clock
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.authix.security.DeviceFailure
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.security.LockSession
import top.yukonga.authix.vault.VaultException
import top.yukonga.authix.vault.VaultStore

internal enum class Page {
    LOADING, CREATE, LOCKED, HOME, EDIT, REORDER, SETTINGS, ENABLE, PASSWORD,
    CAMERA, IMPORT, QR_AUTH, QR,
}

class AuthixState(
    private val scope: CoroutineScope,
    internal val store: VaultStore,
    elapsed: () -> Long,
    private val prefs: Preferences,
    private val clipboard: CodeClipboard,
) {
    internal val session = LockSession(elapsed)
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
    internal var appearance by mutableStateOf(prefs.appearance)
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
        if (page == Page.IMPORT && next != page) {
            preview?.release(accounts)
            preview = null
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
            Page.ENABLE, Page.PASSWORD -> Page.SETTINGS
            Page.QR_AUTH, Page.QR -> Page.EDIT
            else -> Page.HOME
        })
    }

    fun hide() {
        visible = false
        if (page == Page.QR) go(Page.EDIT)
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
        cancelBatch()
        preview?.release()
        preview = null
        qr?.clear()
        qr = null
    }

    fun lock() {
        dispose()
        generation++
        session.invalidate()
        timer?.cancel()
        work?.cancel()
        busy = false
        go(Page.LOADING)
        perform {
            store.lock()
            go(if (store.exists()) Page.LOCKED else Page.CREATE)
            quick = store.hasDevice()
        }
    }

    internal fun perform(action: suspend () -> Unit) {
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
            } catch (_: InvalidAccounts) {
                error = "账户数据无效或超出容量，未更改保险库。"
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

    fun readImage(request: Long, read: suspend () -> String) {
        if (request != generation || page != Page.HOME) return
        perform { acceptCode(read()) }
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
