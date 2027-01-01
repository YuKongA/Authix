import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.kotlinMultiplatform)
    id("module.kotlin-jvm-toolchain")
    id("module.spotless")
}

kotlin {
    listOf(
        macosArm64(),
    ).forEach {
        it.binaries.executable {
            entryPoint = "main"
            binaryOption("bundleId", BuildConfig.APPLICATION_ID)
            binaryOption("smallBinary", "true")
        }
    }

    sourceSets {
        macosArm64Main {
            kotlin.srcDir("src/macosMain/kotlin")
            dependencies {
                implementation(projects.app.shared)
            }
        }
    }
}

compose.desktop {
    nativeApplication {
        targets(kotlin.targets.getByName("macosArm64"))
        distributions {
            targetFormats(TargetFormat.Dmg)
            packageName = BuildConfig.APPLICATION_NAME
            packageVersion = BuildConfig.APPLICATION_VERSION_NAME
            description = "Offline-first two-factor authenticator"
            copyright = "Copyright © 2026 YuKongA"
            macOS {
                bundleID = BuildConfig.APPLICATION_ID
                iconFile = project.file("../desktop/resources/macos/icon.icns")
            }
        }
    }
}
