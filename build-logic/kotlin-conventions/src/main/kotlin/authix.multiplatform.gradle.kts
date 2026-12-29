import top.yukonga.authix.buildlogic.ProjectConfig

plugins {
    id("org.jetbrains.kotlin.multiplatform")
}

kotlin {
    jvmToolchain(ProjectConfig.JVM_VERSION)
}
