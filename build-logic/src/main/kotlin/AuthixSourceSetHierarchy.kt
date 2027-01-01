import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * Applies Authix's custom source set hierarchy:
 *
 * ```
 * commonMain
 * ├── jvmAndAndroidMain
 * │   ├── androidMain
 * │   └── desktopMain
 * └── skikoMain
 *     ├── desktopMain
 *     └── darwinMain
 *         ├── iosMain (iosArm64Main, iosSimulatorArm64Main)
 *         └── macosMain (macosArm64Main)
 * ```
 *
 * Call this after declaring targets so that target-specific source set accessors exist.
 */
fun KotlinMultiplatformExtension.applyAuthixSourceSetHierarchy() {
    sourceSets.apply {
        val commonMain = getByName("commonMain")
        val jvmAndAndroidMain = create("jvmAndAndroidMain") {
            dependsOn(commonMain)
        }
        val skikoMain = create("skikoMain") {
            dependsOn(commonMain)
        }
        val darwinMain = create("darwinMain") {
            dependsOn(skikoMain)
        }
        val iosMain = create("iosMain") {
            dependsOn(darwinMain)
        }
        val macosMain = create("macosMain") {
            dependsOn(darwinMain)
        }

        findByName("androidMain")?.dependsOn(jvmAndAndroidMain)
        named("desktopMain") {
            dependsOn(jvmAndAndroidMain)
            dependsOn(skikoMain)
        }
        named("iosArm64Main") { dependsOn(iosMain) }
        named("iosSimulatorArm64Main") { dependsOn(iosMain) }
        named("macosArm64Main") { dependsOn(macosMain) }
    }
}
