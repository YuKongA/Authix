package top.yukonga.authix.security

import android.content.Context
import androidx.core.content.edit
import top.yukonga.authix.ui.Appearance
import top.yukonga.authix.ui.Preferences

internal class AndroidPreferences(context: Context) : Preferences {
    private val values = context.getSharedPreferences("display", Context.MODE_PRIVATE)

    override var appearance: Appearance
        get() = Appearance.entries.firstOrNull { it.name == values.getString("theme", null) } ?: Appearance.SYSTEM
        set(value) {
            values.edit { putString("theme", value.name) }
        }

    override var blur: Boolean
        get() = values.getBoolean("blur", true)
        set(value) {
            values.edit { putBoolean("blur", value) }
        }

    override var smoothCorners: Boolean
        get() = values.getBoolean("smoothCorners", true)
        set(value) {
            values.edit { putBoolean("smoothCorners", value) }
        }

    override var crossAxisInterception: Boolean
        get() = values.getBoolean("crossAxisInterception", true)
        set(value) {
            values.edit { putBoolean("crossAxisInterception", value) }
        }

    override var allowScreenshots: Boolean
        get() = values.getBoolean("allowScreenshots", false)
        set(value) {
            values.edit { putBoolean("allowScreenshots", value) }
        }

    override var showEditSecret: Boolean
        get() = values.getBoolean("showEditSecret", false)
        set(value) {
            values.edit { putBoolean("showEditSecret", value) }
        }

    override var showNextCode: Boolean
        get() = values.getBoolean("showNextCode", false)
        set(value) {
            values.edit { putBoolean("showNextCode", value) }
        }

    override var showIcons: Boolean
        get() = values.getBoolean("showIcons", false)
        set(value) {
            values.edit { putBoolean("showIcons", value) }
        }

    override var tapToCopy: Boolean
        get() = values.getBoolean("tapToCopy", true)
        set(value) {
            values.edit { putBoolean("tapToCopy", value) }
        }

    override var autoPrompt: Boolean
        get() = values.getBoolean("autoPrompt", true)
        set(value) {
            values.edit { putBoolean("autoPrompt", value) }
        }

    override var lockDelay: Long
        get() = values.getLong("delay", 0L)
        set(value) {
            values.edit { putLong("delay", value) }
        }
}
