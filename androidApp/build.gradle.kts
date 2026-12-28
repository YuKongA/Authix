plugins {
    alias(libs.plugins.android.app)
    alias(libs.plugins.kotlin.compose)
}

kotlin { jvmToolchain(21) }

android {
    namespace = "top.yukonga.authix"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "top.yukonga.authix"
        minSdk = 30
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true }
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
