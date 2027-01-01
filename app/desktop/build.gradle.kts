import dev.nucleusframework.desktop.application.dsl.CompressionLevel
import dev.nucleusframework.desktop.application.dsl.NativeImageOptimization
import dev.nucleusframework.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.composeHotReload)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.nucleus)
    id("module.kotlin-jvm-toolchain")
    id("module.spotless")
}

kotlin {
    jvm("desktop")

    sourceSets {
        named("desktopMain") {
            dependencies {
                implementation(projects.app.shared)
                implementation(libs.jetbrains.compose.foundation)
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
        imageName = BuildConfig.APPLICATION_NAME
        optimization = NativeImageOptimization.SIZE
    }

    nativeDistributions {
        targetFormats(TargetFormat.Dmg, TargetFormat.Exe, TargetFormat.Msi, TargetFormat.Deb)
        packageName = BuildConfig.APPLICATION_NAME
        packageVersion = BuildConfig.APPLICATION_VERSION_NAME
        description = "Offline-first two-factor authenticator"
        copyright = "Copyright © 2026 YuKongA"

        cleanupNativeLibs = true
        compressionLevel = CompressionLevel.Maximum

        macOS {
            bundleID = BuildConfig.APPLICATION_ID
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
