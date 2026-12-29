import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import top.yukonga.authix.buildlogic.ProjectConfig

plugins {
    id("authix.multiplatform")
    id("authix.compose")
    alias(libs.plugins.compose.hotReload)
}

kotlin {
    jvm("desktop")

    sourceSets {
        named("desktopMain") {
            dependencies {
                implementation(projects.shared)
                implementation(libs.miuix.window)
                implementation(libs.miuix.squircle)
                implementation(libs.foundation)
                implementation(libs.nucleus.darkmode.detector)
            }
        }
    }
}

compose.desktop {
    application {
        mainClass = "Main_desktopKt"
        jvmArgs += listOf(
            "--enable-native-access=ALL-UNNAMED",
            "-Dskiko.rendering.macos.metalSynchronousLiveResize=true",
            "-Dskiko.rendering.windows.direct3DSynchronousLiveResize=true",
        )
        if (System.getProperty("os.name").startsWith("Linux")) {
            jvmArgs += listOf(
                "--add-opens=java.desktop/sun.awt=ALL-UNNAMED",
                "--add-opens=java.desktop/sun.awt.X11=ALL-UNNAMED",
                "--add-opens=java.desktop/java.awt=ALL-UNNAMED",
            )
        }
        if (System.getProperty("os.name").lowercase().contains("win")) {
            jvmArgs += listOf(
                "--add-opens=java.desktop/sun.awt=ALL-UNNAMED",
                "--add-opens=java.desktop/sun.awt.windows=ALL-UNNAMED",
            )
        }
        buildTypes.release.proguard {
            isEnabled = true
            optimize = false
            configurationFiles.from(project.file("proguard-rules.pro"))
        }
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = ProjectConfig.APP_NAME
            packageVersion = ProjectConfig.VERSION_NAME
            description = "Offline-first two-factor authenticator"
            copyright = "Copyright © 2026 YuKongA"
            macOS {
                bundleID = ProjectConfig.PACKAGE_NAME
                jvmArgs("-Dapple.awt.application.appearance=system")
            }
            windows {
                dirChooser = true
                perUserInstall = true
            }
        }
    }
}
