@file:Suppress("UnstableApiUsage")

plugins {
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.kotlinMultiplatform)
    id("module.kotlin-jvm-toolchain")
    id("module.spotless")
}

kotlin {
    android {
        androidResources.enable = true
        buildToolsVersion = BuildConfig.BUILD_TOOLS_VERSION
        compileSdk {
            version =
                release(BuildConfig.COMPILE_SDK) {
                    minorApiLevel = BuildConfig.COMPILE_SDK_MINOR
                }
        }
        minSdk = BuildConfig.MIN_SDK
        namespace = BuildConfig.APPLICATION_SHARED_ID
        withHostTest {}
    }

    jvm("desktop")

    listOf(
        iosArm64(),
        iosSimulatorArm64(),
    ).forEach {
        it.binaries.framework {
            baseName = "shared"
            isStatic = true
            binaryOption("bundleId", BuildConfig.APPLICATION_ID)
            binaryOption("smallBinary", "true")
        }
    }

    macosArm64()

    applyAuthixSourceSetHierarchy()

    sourceSets {
        commonMain.dependencies {
            api(projects.core)
            api(libs.jetbrains.compose.foundation)
            api(libs.jetbrains.compose.components.resources)
            api(libs.miuix.ui)
            api(libs.miuix.glass)
            api(libs.miuix.nav)
            api(libs.miuix.squircle)
            implementation(libs.androidx.navigationevent)
            implementation(libs.miuix.preference)
            implementation(libs.miuix.icons.symbol)
        }
        getByName("jvmAndAndroidMain").dependencies {
            api(libs.zxing.core)
        }
        androidMain.dependencies {
            implementation(libs.androidsvg)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

compose.resources {
    packageOfResClass = "top.yukonga.authix.resources"
    publicResClass = true
}
