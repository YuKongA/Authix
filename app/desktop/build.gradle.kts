import dev.nucleusframework.desktop.application.dsl.CompressionLevel
import dev.nucleusframework.desktop.application.dsl.NativeImageOptimization
import dev.nucleusframework.desktop.application.dsl.TargetFormat
import top.yukonga.authix.buildlogic.ProjectConfig

plugins {
    id("authix.multiplatform")
    id("authix.compose")
    alias(libs.plugins.compose.hotReload)
    alias(libs.plugins.nucleus)
}

kotlin {
    jvm("desktop")

    sourceSets {
        named("desktopMain") {
            dependencies {
                implementation(projects.shared)
                implementation(libs.foundation)
                implementation(libs.nucleus.application)
                implementation(libs.nucleus.window.runtime)
                implementation(libs.filekit.dialogs)
            }
        }
    }
}

nucleus.application {
    mainClass = "Main_desktopKt"
    buildTypes.release.proguard {
        isEnabled = true
        optimize = false
        obfuscate = false
        joinOutputJars = true
        configurationFiles.from(project.file("proguard-rules.pro"))
    }

    graalvm {
        isEnabled = true
        imageName = ProjectConfig.APP_NAME
        optimization = NativeImageOptimization.SIZE
    }

    nativeDistributions {
        targetFormats(TargetFormat.Dmg, TargetFormat.Exe, TargetFormat.Msi, TargetFormat.Deb)
        packageName = ProjectConfig.APP_NAME
        packageVersion = ProjectConfig.VERSION_NAME
        description = "Offline-first two-factor authenticator"
        copyright = "Copyright © 2026 YuKongA"

        cleanupNativeLibs = true
        compressionLevel = CompressionLevel.Maximum

        macOS {
            bundleID = ProjectConfig.PACKAGE_NAME
            iconFile = project.file("resources/macos/icon.icns")
        }
        linux {
            iconFile = project.file("resources/linux/icon.png")
        }
        windows {
            dirChooser = true
            iconFile = project.file("resources/windows/icon.ico")
            msi {
                perMachine = false
            }
        }
    }
}
