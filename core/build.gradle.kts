@file:Suppress("UnstableApiUsage")

plugins {
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
    alias(libs.plugins.kotlinMultiplatform)
    id("module.kotlin-jvm-toolchain")
    id("module.spotless")
}

kotlin {
    android {
        buildToolsVersion = BuildConfig.BUILD_TOOLS_VERSION
        compileSdk {
            version =
                release(BuildConfig.COMPILE_SDK) {
                    minorApiLevel = BuildConfig.COMPILE_SDK_MINOR
                }
        }
        minSdk = BuildConfig.MIN_SDK
        namespace = BuildConfig.CORE_ID
        withHostTest {}
    }

    jvm("desktop")

    iosArm64()
    iosSimulatorArm64()
    macosArm64()
    linuxX64()
    mingwX64()

    applyAuthixSourceSetHierarchy()

    sourceSets {
        val commonMain = getByName("commonMain")
        val posixMain =
            create("posixMain") {
                dependsOn(commonMain)
            }
        val linuxMain =
            create("linuxMain") {
                dependsOn(posixMain)
            }
        val mingwMain =
            create("mingwMain") {
                dependsOn(commonMain)
            }

        named("darwinMain") { dependsOn(posixMain) }
        named("linuxX64Main") { dependsOn(linuxMain) }
        named("mingwX64Main") { dependsOn(mingwMain) }

        commonMain.dependencies {
            api(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.cryptography.core)
            implementation(libs.cryptography.provider.optimal)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
