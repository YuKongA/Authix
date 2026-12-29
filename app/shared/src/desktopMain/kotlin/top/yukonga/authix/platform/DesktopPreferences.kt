package top.yukonga.authix.platform

import top.yukonga.authix.ui.Appearance
import top.yukonga.authix.ui.Preferences
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.Properties

class DesktopPreferences(directory: File = DesktopStorage.configDirectory()) : Preferences {
    private val target = File(directory, "preferences.properties")
    private val staged = File(directory, "preferences.properties.tmp")
    private val props = Properties().apply {
        if (target.isFile) {
            try {
                FileInputStream(target).use(::load)
            } catch (_: Exception) {
                // Fall back to defaults if the preferences file cannot be read.
            }
        }
    }

    private fun save() {
        try {
            target.parentFile?.mkdirs()
            FileOutputStream(staged).use { out ->
                DesktopStorage.restrictFile(staged)
                props.store(out, null)
                out.fd.sync()
            }
            Files.move(staged.toPath(), target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } catch (_: Exception) {
            // Best-effort persistence.
        }
    }

    private fun getBoolean(key: String, default: Boolean): Boolean =
        props.getProperty(key)?.toBooleanStrictOrNull() ?: default

    private fun setBoolean(key: String, value: Boolean) {
        props.setProperty(key, value.toString())
        save()
    }

    override var appearance: Appearance
        get() = Appearance.entries.firstOrNull { it.name == props.getProperty("theme") } ?: Appearance.SYSTEM
        set(value) {
            props.setProperty("theme", value.name)
            save()
        }

    override var blur: Boolean
        get() = getBoolean("blur", true)
        set(value) = setBoolean("blur", value)

    override var smoothCorners: Boolean
        get() = getBoolean("smoothCorners", true)
        set(value) = setBoolean("smoothCorners", value)

    override var crossAxisInterception: Boolean
        get() = getBoolean("crossAxisInterception", true)
        set(value) = setBoolean("crossAxisInterception", value)

    override var allowScreenshots: Boolean
        get() = getBoolean("allowScreenshots", false)
        set(value) = setBoolean("allowScreenshots", value)

    override var showEditSecret: Boolean
        get() = getBoolean("showEditSecret", false)
        set(value) = setBoolean("showEditSecret", value)

    override var showNextCode: Boolean
        get() = getBoolean("showNextCode", false)
        set(value) = setBoolean("showNextCode", value)

    override var showIcons: Boolean
        get() = getBoolean("showIcons", false)
        set(value) = setBoolean("showIcons", value)

    override var tapToCopy: Boolean
        get() = getBoolean("tapToCopy", true)
        set(value) = setBoolean("tapToCopy", value)

    override var autoPrompt: Boolean
        get() = getBoolean("autoPrompt", true)
        set(value) = setBoolean("autoPrompt", value)

    override var lockDelay: Long
        get() = props.getProperty("delay")?.toLongOrNull() ?: 0L
        set(value) {
            props.setProperty("delay", value.toString())
            save()
        }
}
