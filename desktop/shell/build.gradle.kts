// The desktop apps' shared shell code: settings, strings, looks and generated tables, written once in common Kotlin.
// OS calls live in platform-specific modules.

plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

apply(from = "tables.gradle.kts")
apply(from = "looks.gradle.kts")
apply(from = "art.gradle.kts")

kotlin {
    mingwX64()
    linuxX64()

    sourceSets {
        commonMain {
            kotlin.srcDir(files(layout.buildDirectory.dir("generated/strings")).builtBy("generateStrings"))
            kotlin.srcDir(files(layout.buildDirectory.dir("generated/looks")).builtBy("generateDesktopLooks"))
            kotlin.srcDir(files(layout.buildDirectory.dir("generated/art")).builtBy("generateDeviceArt"))
            dependencies {
                api(project(":core"))
            }
        }
        commonTest {
            dependencies {
                implementation(kotlin("test"))
            }
        }
    }
}
