package top.yukonga.authix.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.authix.security.DeviceFailure
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.security.LockSession
import top.yukonga.authix.vault.VaultException
import top.yukonga.authix.vault.VaultStore

internal enum class Page { LOADING, CREATE, LOCKED, SETTINGS, ENABLE, PASSWORD }

class AuthixState(
    private val scope: CoroutineScope,
    internal val store: VaultStore,
    elapsed: () -> Long,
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
    internal var timeout by mutableStateOf(30_000L)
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

    fun canGoBack() = page == Page.ENABLE || page == Page.PASSWORD

    fun back() {
        if (!busy && canGoBack()) go(Page.SETTINGS)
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

    fun lock() {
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
        store.create(password, byteArrayOf())
        go(Page.SETTINGS)
    }

    internal fun unlock(password: String, device: DeviceUnlock?) = perform {
        val bytes = if (device == null) store.unlock(password) else store.unlockWithDevice(device)
        bytes.fill(0)
        go(Page.SETTINGS)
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
