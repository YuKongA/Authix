plugins {
    alias(libs.plugins.android.app)
    alias(libs.plugins.kotlin.compose)
}

kotlin { jvmToolchain(21) }

val appName = "Authix"
val appVersionName = "1.0.0"
val appVersionCode = runCatching {
    providers.exec {
        workingDir(layout.settingsDirectory)
        commandLine("git", "rev-list", "--count", "HEAD")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim().toIntOrNull()
}.getOrNull() ?: 1

android {
    namespace = "top.yukonga.authix"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "top.yukonga.authix"
        minSdk = 30
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes {
        release {
            optimization.enable = true
            vcsInfo.include = false
            proguardFiles("proguard-rules.pro")
        }
    }
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    buildFeatures { compose = true }
}

base {
    archivesName.set("$appName-v$appVersionName($appVersionCode)")
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.activity)
    implementation(libs.biometric)
    implementation(libs.camera.core)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.zxing)
    androidTestImplementation(libs.resources)
    androidTestImplementation(libs.foundation)
    androidTestImplementation(libs.compose.test)
    debugImplementation(libs.compose.test.manifest)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.runner)
    androidTestImplementation(libs.coroutines.test)
}
