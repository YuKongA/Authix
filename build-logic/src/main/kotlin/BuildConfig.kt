import org.gradle.api.Project

object BuildConfig {
    const val APPLICATION_NAME = "Authix"
    const val APPLICATION_VERSION_NAME = "1.0.0"
    const val APPLICATION_ID = "top.yukonga.authix"
    const val APPLICATION_SHARED_ID = "top.yukonga.authix.shared"
    const val CORE_ID = "top.yukonga.authix.core"
    const val COMPILE_SDK = 37
    const val COMPILE_SDK_MINOR = 2
    const val TARGET_SDK = 37
    const val MIN_SDK = 30
    const val BUILD_TOOLS_VERSION = "37.0.0"
    const val JDK_VERSION = 21
}

fun Project.getGitVersionCode(): Int = providers.exec {
    workingDir(layout.settingsDirectory)
    commandLine("git", "rev-list", "--count", "HEAD")
    isIgnoreExitValue = true
}.standardOutput.asText.map { it.trim().toIntOrNull() ?: 1 }.get()

fun Project.getGitHashShort(): String = providers.exec {
    workingDir(layout.settingsDirectory)
    commandLine("git", "rev-parse", "--short", "HEAD")
    isIgnoreExitValue = true
}.standardOutput.asText.map { it.trim().ifEmpty { "dev" } }.get()
