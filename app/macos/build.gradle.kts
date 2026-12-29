import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import top.yukonga.authix.buildlogic.ProjectConfig

plugins {
    id("authix.multiplatform")
    id("authix.compose")
}

kotlin {
    macosArm64 {
        binaries.executable {
            entryPoint = "main"
            binaryOption("bundleId", ProjectConfig.PACKAGE_NAME)
            binaryOption("smallBinary", "true")
        }
    }

    sourceSets {
        macosArm64Main {
            kotlin.srcDir("src/macosMain/kotlin")
            dependencies {
                implementation(projects.shared)
            }
        }
    }
}

compose.desktop {
    nativeApplication {
        targets(kotlin.targets.getByName("macosArm64"))
        distributions {
            targetFormats(TargetFormat.Dmg)
            packageName = ProjectConfig.APP_NAME
            packageVersion = ProjectConfig.VERSION_NAME
            description = "Offline-first two-factor authenticator"
            copyright = "Copyright © 2026 YuKongA"
            macOS {
                bundleID = ProjectConfig.PACKAGE_NAME
                iconFile = project.file("../desktop/resources/macos/icon.icns")
            }
        }
    }
}
