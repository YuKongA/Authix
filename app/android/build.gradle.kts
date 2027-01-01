@file:Suppress("UnstableApiUsage")

import java.util.Properties

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
    id("module.kotlin-jvm-toolchain")
    id("module.spotless")
}

val localProperties =
    providers
        .fileContents(layout.settingsDirectory.file("local.properties"))
        .asText
        .orElse("")
        .map { contents ->
            Properties().apply { contents.reader().use { load(it) } }
        }

fun signingProperty(name: String) =
    localProperties
        .map { it.getProperty(name) }
        .orElse(providers.environmentVariable(name))

val keystoreFile = signingProperty("KEYSTORE_PATH").orNull?.takeIf { it.isNotBlank() }?.let(rootProject::file)
val keystorePwd = signingProperty("KEYSTORE_PASS").orNull?.takeIf { it.isNotBlank() }
val signingAlias = signingProperty("KEY_ALIAS").orNull?.takeIf { it.isNotBlank() }
val signingPassword = signingProperty("KEY_PASSWORD").orNull?.takeIf { it.isNotBlank() }
val hasReleaseSigning =
    keystoreFile != null &&
        keystorePwd != null &&
        signingAlias != null &&
        signingPassword != null

val gitVersionCode = getGitVersionCode()

android {
    buildToolsVersion = BuildConfig.BUILD_TOOLS_VERSION
    compileSdk {
        version =
            release(BuildConfig.COMPILE_SDK) {
                minorApiLevel = BuildConfig.COMPILE_SDK_MINOR
            }
    }
    defaultConfig {
        applicationId = BuildConfig.APPLICATION_ID
        minSdk = BuildConfig.MIN_SDK
        targetSdk = BuildConfig.TARGET_SDK
        versionCode = gitVersionCode
        versionName = BuildConfig.APPLICATION_VERSION_NAME
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    namespace = BuildConfig.APPLICATION_ID
    if (keystoreFile != null && keystorePwd != null && signingAlias != null && signingPassword != null) {
        signingConfigs {
            create("release") {
                storeFile = keystoreFile
                storePassword = keystorePwd
                keyAlias = signingAlias
                keyPassword = signingPassword
                enableV3Signing = true
                enableV4Signing = true
            }
        }
    }
    buildTypes {
        release {
            optimization.enable = true
            vcsInfo.include = false
            proguardFiles("proguard-rules.pro")
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("release")
        }
        debug {
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("release")
        }
    }
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    buildFeatures {
        compose = true
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

base {
    archivesName.set(
        "${BuildConfig.APPLICATION_NAME}-v${BuildConfig.APPLICATION_VERSION_NAME}($gitVersionCode)",
    )
}

dependencies {
    implementation(projects.app.shared)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    androidTestImplementation(libs.jetbrains.compose.components.resources)
    androidTestImplementation(libs.jetbrains.compose.foundation)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.runner)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
