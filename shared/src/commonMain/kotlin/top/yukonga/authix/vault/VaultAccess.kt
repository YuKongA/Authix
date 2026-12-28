package top.yukonga.authix.vault

/** Authenticated on-disk protection mode. Automatic access never counts as device authentication. */
enum class Protection(internal val flag: Byte, val hasPassword: Boolean, val hasDevice: Boolean) {
    PASSWORD(0, true, false),
    COMBINED(1, true, true),
    DEVICE(2, false, true),
    AUTOMATIC(3, false, false),
}

/** Short-lived authorization for a single operation. Never stored in the navigation stack. */
sealed class VaultAccess(val protection: Protection) {
    class Password(val value: String) : VaultAccess(Protection.PASSWORD)
    class Device(val key: DeviceKey) : VaultAccess(Protection.DEVICE)
    class Automatic(val key: DeviceKey) : VaultAccess(Protection.AUTOMATIC)
}
