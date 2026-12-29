package top.yukonga.authix.buildlogic

import org.gradle.api.Project
import org.gradle.api.provider.Provider

object ProjectConfig {
    const val JVM_VERSION = 21
    const val APP_NAME = "Authix"
    const val PACKAGE_NAME = "top.yukonga.authix"
    const val VERSION_NAME = "1.0.0"

    object Android {
        const val COMPILE_SDK = 37
        const val COMPILE_SDK_MINOR = 2
        const val TARGET_SDK = 37
        const val MIN_SDK = 30
        const val BUILD_TOOLS_VERSION = "37.0.0"
    }
}

fun Project.getGitVersionCode(): Provider<Int> = providers.exec {
    workingDir(layout.settingsDirectory)
    commandLine("git", "rev-list", "--count", "HEAD")
    isIgnoreExitValue = true
}.standardOutput.asText.map { it.trim().toIntOrNull() ?: 1 }
