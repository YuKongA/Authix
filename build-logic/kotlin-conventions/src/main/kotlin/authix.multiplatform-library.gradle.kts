plugins {
    id("authix.multiplatform")
}

kotlin {
    jvm("desktop")
    iosArm64()
    iosSimulatorArm64()
    macosArm64()
}
