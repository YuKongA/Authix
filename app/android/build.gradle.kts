@file:Suppress("UnstableApiUsage")

import java.util.Properties

plugins {
    id("authix.android-application")
    id("authix.compose-compiler")
}

val localProperties = providers.fileContents(layout.settingsDirectory.file("local.properties"))
    .asText.orElse("").map { contents ->
        Properties().apply { contents.reader().use { load(it) } }
    }

fun signingProperty(name: String) = localProperties.map { it.getProperty(name) }
    .orElse(providers.environmentVariable(name))

val keystorePath = signingProperty("KEYSTORE_PATH").orNull
val keystorePwd = signingProperty("KEYSTORE_PASS").orNull
val signingAlias = signingProperty("KEY_ALIAS").orNull
val signingPassword = signingProperty("KEY_PASSWORD").orNull

android {
    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    if (keystorePath != null) {
        signingConfigs {
            create("release") {
                storeFile = file(keystorePath)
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
            if (keystorePath != null) signingConfig = signingConfigs.getByName("release")
        }
        debug {
            if (keystorePath != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    buildFeatures { compose = true }
}

dependencies {
    implementation(projects.shared)
    implementation(libs.activity)
    implementation(libs.biometric)
    implementation(libs.camera.core)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    androidTestImplementation(libs.resources)
    androidTestImplementation(libs.foundation)
    androidTestImplementation(libs.compose.test)
    debugImplementation(libs.compose.test.manifest)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.runner)
    androidTestImplementation(libs.coroutines.test)
}
