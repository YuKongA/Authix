@file:Suppress("UnstableApiUsage")

import top.yukonga.authix.buildlogic.ProjectConfig
import top.yukonga.authix.buildlogic.getGitVersionCode

plugins {
    id("com.android.application")
}

kotlin {
    jvmToolchain(ProjectConfig.JVM_VERSION)
}

val gitVersionCode = getGitVersionCode()

android {
    namespace = ProjectConfig.PACKAGE_NAME
    compileSdk {
        version = release(ProjectConfig.Android.COMPILE_SDK) {
            minorApiLevel = ProjectConfig.Android.COMPILE_SDK_MINOR
        }
    }
    buildToolsVersion = ProjectConfig.Android.BUILD_TOOLS_VERSION
    defaultConfig {
        applicationId = ProjectConfig.PACKAGE_NAME
        minSdk = ProjectConfig.Android.MIN_SDK
        targetSdk = ProjectConfig.Android.TARGET_SDK
        versionCode = gitVersionCode.get()
        versionName = ProjectConfig.VERSION_NAME
    }
}

base {
    archivesName.set(
        gitVersionCode.map { "${ProjectConfig.APP_NAME}-v${ProjectConfig.VERSION_NAME}($it)" },
    )
}
