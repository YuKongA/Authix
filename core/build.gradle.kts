@file:Suppress("UnstableApiUsage")

import top.yukonga.authix.buildlogic.applyAuthixSourceSetHierarchy

plugins {
    id("authix.multiplatform-library")
    id("authix.android-library")
}

kotlin {
    android {
        withHostTest {}
    }

    applyAuthixSourceSetHierarchy()

    sourceSets {
        commonMain.dependencies {
            api(libs.coroutines.core)
            implementation(libs.serialization.json)
            implementation(libs.crypto.core)
            implementation(libs.crypto.optimal)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
        }
    }
}
