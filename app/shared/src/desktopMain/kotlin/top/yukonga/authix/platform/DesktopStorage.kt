package top.yukonga.authix.platform

import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission

internal object DesktopStorage {
    fun dataDirectory(): File = ensurePrivateDir(resolveDataDir())
    fun configDirectory(): File = ensurePrivateDir(resolveConfigDir())

    private fun resolveDataDir(): File {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        val home = System.getProperty("user.home").orEmpty()
        return when {
            os.contains("mac") -> File(home, "Library/Application Support/Authix")

            os.contains("win") -> {
                val base = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
                    ?: System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
                    ?: home
                File(base, "Authix")
            }

            else -> {
                val xdg = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
                if (xdg != null) File(xdg, "authix") else File(home, ".local/share/authix")
            }
        }
    }

    private fun resolveConfigDir(): File {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        val home = System.getProperty("user.home").orEmpty()
        return when {
            os.contains("mac") -> File(home, "Library/Application Support/Authix")

            os.contains("win") -> {
                val base = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
                    ?: System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
                    ?: home
                File(base, "Authix")
            }

            else -> {
                val xdg = System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() }
                if (xdg != null) File(xdg, "authix") else File(home, ".config/authix")
            }
        }
    }

    private fun ensurePrivateDir(dir: File): File {
        if (!dir.exists()) dir.mkdirs()
        try {
            Files.setPosixFilePermissions(
                dir.toPath(),
                setOf(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.OWNER_EXECUTE,
                ),
            )
        } catch (_: Exception) {
            // Non-POSIX filesystems (e.g., Windows) do not support POSIX permissions.
        }
        return dir
    }

    internal fun restrictFile(file: File) {
        try {
            Files.setPosixFilePermissions(
                file.toPath(),
                setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
            )
        } catch (_: Exception) {
            // Non-POSIX filesystems (e.g., Windows) do not support POSIX permissions.
        }
    }
}
