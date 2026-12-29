@file:Suppress("UnstableApiUsage")

import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import top.yukonga.authix.buildlogic.ProjectConfig
import top.yukonga.authix.buildlogic.applyAuthixSourceSetHierarchy

plugins {
    id("authix.multiplatform-library")
    id("authix.android-library")
    id("authix.compose")
}

kotlin {
    android {
        androidResources.enable = true
        withHostTest {}
    }

    fun iosTargets(config: KotlinNativeTarget.() -> Unit) {
        iosArm64(config)
        iosSimulatorArm64(config)
    }

    iosTargets {
        binaries.framework {
            baseName = "shared"
            isStatic = true
            binaryOption("bundleId", ProjectConfig.PACKAGE_NAME)
            binaryOption("smallBinary", "true")
        }
    }

    applyAuthixSourceSetHierarchy()

    sourceSets {
        commonMain.dependencies {
            api(projects.core)
            api(libs.foundation)
            api(libs.resources)
            api(libs.miuix.ui)
            api(libs.miuix.glass)
            api(libs.miuix.nav)
            api(libs.miuix.squircle)
            implementation(libs.navigationevent)
            implementation(libs.miuix.preference)
            implementation(libs.miuix.icons)
        }
        getByName("jvmAndAndroidMain").dependencies {
            api(libs.zxing)
        }
        getByName("androidMain").dependencies {
            implementation(libs.androidsvg)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
        }
    }
}

compose.resources {
    packageOfResClass = "top.yukonga.authix.resources"
    publicResClass = true
}
