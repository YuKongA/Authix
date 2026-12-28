package top.yukonga.authix.security

import top.yukonga.authix.vault.DeviceKey

enum class DeviceBinding { READY, UNAVAILABLE, INVALIDATED }

interface DeviceUnlock : DeviceKey {
    val available: Boolean
    suspend fun bindingStatus(): DeviceBinding
    suspend fun removeKey()
}

class DeviceFailure(val problem: Problem) : Exception(problem.name) {
    enum class Problem(val description: String) {
        NO_LOCK("先在系统设置中启用锁屏 PIN、图案或密码，再开启快捷解锁。"),
        CANCELLED("已取消系统验证。"),
        LOCKOUT("系统验证已锁定，请稍后重试或使用主密码。"),
        INVALIDATED("设备密钥已失效。请用主密码解锁，再到设置中重新开启快捷解锁。"),
        UNAVAILABLE("系统验证暂不可用，请重试或使用主密码。"),
    }
}
