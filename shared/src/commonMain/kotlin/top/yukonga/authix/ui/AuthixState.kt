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

internal enum class Page { LOADING, CREATE, LOCKED, HOME, EDIT, REORDER, SETTINGS, ENABLE, PASSWORD }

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

    fun start() = perform {
        if (store.exists()) {
            go(Page.LOCKED)
            quick = store.hasDevice()
        } else go(Page.CREATE)
    }

    internal fun go(next: Page) {
        page = next
        error = null
    }

    fun canGoBack() = when (page) {
        Page.LOADING, Page.CREATE, Page.LOCKED, Page.HOME -> false
        else -> true
    }

    fun back() {
        if (busy || !canGoBack()) return
        go(if (page == Page.ENABLE || page == Page.PASSWORD) Page.SETTINGS else Page.HOME)
    }

    fun hide() { visible = false }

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
