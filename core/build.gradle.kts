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

    linuxX64()
    mingwX64()

    applyAuthixSourceSetHierarchy()

    sourceSets {
        val commonMain = getByName("commonMain")
        val posixMain = create("posixMain") {
            dependsOn(commonMain)
        }
        val linuxMain = create("linuxMain") {
            dependsOn(posixMain)
        }
        val mingwMain = create("mingwMain") {
            dependsOn(commonMain)
        }

        named("darwinMain") { dependsOn(posixMain) }
        named("linuxX64Main") { dependsOn(linuxMain) }
        named("mingwX64Main") { dependsOn(mingwMain) }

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
