package top.yukonga.authix.ui

enum class Appearance(val label: String) { SYSTEM("跟随系统"), LIGHT("浅色"), DARK("深色") }

interface Preferences {
    var appearance: Appearance
    var blur: Boolean
    var smoothCorners: Boolean
    var autoPrompt: Boolean
    var lockDelay: Long
}

fun interface CodeClipboard {
    fun copy(code: String)
}
