package top.yukonga.authix.ui

enum class Appearance { SYSTEM, LIGHT, DARK }

interface Preferences {
    var appearance: Appearance
    var blur: Boolean
    var smoothCorners: Boolean
    var crossAxisInterception: Boolean
    var allowScreenshots: Boolean
    var showEditSecret: Boolean
    var showNextCode: Boolean
    var showIcons: Boolean
    var tapToCopy: Boolean
    var autoPrompt: Boolean
    var lockDelay: Long
}

fun interface CodeClipboard {
    fun copy(code: String)
}
