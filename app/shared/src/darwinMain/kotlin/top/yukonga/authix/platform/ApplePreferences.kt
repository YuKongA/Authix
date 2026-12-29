package top.yukonga.authix.platform

import platform.Foundation.NSUserDefaults
import top.yukonga.authix.ui.Appearance
import top.yukonga.authix.ui.Preferences

class ApplePreferences(
    private val defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults,
) : Preferences {
    private fun getBool(key: String, default: Boolean): Boolean =
        if (defaults.objectForKey(key) == null) default else defaults.boolForKey(key)

    override var appearance: Appearance
        get() = Appearance.entries.firstOrNull { it.name == defaults.stringForKey("authix.theme") } ?: Appearance.SYSTEM
        set(value) {
            defaults.setObject(value.name, forKey = "authix.theme")
        }

    override var blur: Boolean
        get() = getBool("authix.blur", true)
        set(value) {
            defaults.setBool(value, forKey = "authix.blur")
        }

    override var smoothCorners: Boolean
        get() = getBool("authix.smoothCorners", true)
        set(value) {
            defaults.setBool(value, forKey = "authix.smoothCorners")
        }

    override var crossAxisInterception: Boolean
        get() = getBool("authix.crossAxisInterception", true)
        set(value) {
            defaults.setBool(value, forKey = "authix.crossAxisInterception")
        }

    override var allowScreenshots: Boolean
        get() = getBool("authix.allowScreenshots", false)
        set(value) {
            defaults.setBool(value, forKey = "authix.allowScreenshots")
        }

    override var showEditSecret: Boolean
        get() = getBool("authix.showEditSecret", false)
        set(value) {
            defaults.setBool(value, forKey = "authix.showEditSecret")
        }

    override var showNextCode: Boolean
        get() = getBool("authix.showNextCode", false)
        set(value) {
            defaults.setBool(value, forKey = "authix.showNextCode")
        }

    override var showIcons: Boolean
        get() = getBool("authix.showIcons", false)
        set(value) {
            defaults.setBool(value, forKey = "authix.showIcons")
        }

    override var tapToCopy: Boolean
        get() = getBool("authix.tapToCopy", true)
        set(value) {
            defaults.setBool(value, forKey = "authix.tapToCopy")
        }

    override var autoPrompt: Boolean
        get() = getBool("authix.autoPrompt", true)
        set(value) {
            defaults.setBool(value, forKey = "authix.autoPrompt")
        }

    override var lockDelay: Long
        get() = if (defaults.objectForKey("authix.delay") == null) 0L else defaults.integerForKey("authix.delay").toLong()
        set(value) {
            defaults.setInteger(value, forKey = "authix.delay")
        }
}
