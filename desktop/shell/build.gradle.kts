// The desktop apps' shared shell code: what the desktop systems all need and Android does not (the settings file, the strings
// table, the looks), written once in common Kotlin (docs/DESKTOP.md). Only the OS calls live in desktop/windows, desktop/linux and,
// later, desktop/macos.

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
