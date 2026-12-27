package top.yukonga.authix.security

import android.content.Context
import top.yukonga.authix.ui.Appearance
import top.yukonga.authix.ui.Preferences

internal class AndroidPreferences(context: Context) : Preferences {
    private val values = context.getSharedPreferences("display", Context.MODE_PRIVATE)

    override var appearance: Appearance
        get() = Appearance.entries.firstOrNull { it.name == values.getString("theme", null) } ?: Appearance.SYSTEM
        set(value) { values.edit().putString("theme", value.name).apply() }

    override var lockDelay: Long
        get() = values.getLong("delay", 30_000L)
        set(value) { values.edit().putLong("delay", value).apply() }
}
