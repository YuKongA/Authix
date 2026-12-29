@file:Suppress("UnstableApiUsage")

import top.yukonga.authix.buildlogic.ProjectConfig

plugins {
    id("authix.multiplatform")
    id("com.android.kotlin.multiplatform.library")
}

kotlin {
    android {
        buildToolsVersion = ProjectConfig.Android.BUILD_TOOLS_VERSION
        compileSdk {
            version = release(ProjectConfig.Android.COMPILE_SDK) {
                minorApiLevel = ProjectConfig.Android.COMPILE_SDK_MINOR
            }
        }
        minSdk = ProjectConfig.Android.MIN_SDK
        namespace = "${ProjectConfig.PACKAGE_NAME}.${project.name}"
    }
}
