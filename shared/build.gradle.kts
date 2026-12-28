plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose)
}

kotlin {
    jvmToolchain(21)
    android {
        namespace = "top.yukonga.authix.shared"
        compileSdk { version = release(37) { minorApiLevel = 2 } }
        minSdk = 30
        androidResources.enable = true
        withHostTest {}
    }
    jvm()
    sourceSets {
        getByName("androidMain").kotlin.srcDir("src/jvmAndAndroidMain/kotlin")
        getByName("jvmMain").kotlin.srcDir("src/jvmAndAndroidMain/kotlin")
        commonMain.dependencies {
            implementation(libs.foundation)
            implementation(libs.resources)
            implementation(libs.miuix.ui)
            implementation(libs.miuix.glass)
            implementation(libs.miuix.nav)
            implementation(libs.navigationevent)
            implementation(libs.reorderable)
            implementation(libs.miuix.preference)
            implementation(libs.miuix.icons)
            implementation(libs.coroutines.core)
            implementation(libs.serialization.json)
            implementation(libs.crypto.core)
        }
        androidMain.dependencies { implementation(libs.crypto.jdk) }
        jvmMain.dependencies { implementation(libs.crypto.jdk) }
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
