package top.yukonga.authix.security

import top.yukonga.authix.vault.DeviceKey

enum class DeviceBinding { READY, UNAVAILABLE, INVALIDATED }

interface DeviceUnlock : DeviceKey {
    val available: Boolean
    suspend fun bindingStatus(): DeviceBinding
    suspend fun removeKey()
}

class DeviceFailure(val problem: Problem) : Exception(problem.name) {
    enum class Problem { NO_LOCK, CANCELLED, LOCKOUT, INVALIDATED, UNAVAILABLE }
}
