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
        NO_LOCK("请先在系统设置中启用锁屏 PIN、图案或密码，再开启设备解锁。"),
        CANCELLED("已取消系统验证。"),
        LOCKOUT("系统验证已锁定，请稍后再试。"),
        INVALIDATED("本机密钥已失效。请在新安装的 Authix 中从加密备份还原。"),
        UNAVAILABLE("本机安全服务暂不可用，请稍后重试。"),
    }
}
