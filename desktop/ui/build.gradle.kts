// The desktop apps' screens and drawing toolkit, in common Kotlin. Each system's module backs Canvas with its own drawing calls.

plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    mingwX64()
    linuxX64()

    sourceSets {
        commonMain {
            dependencies {
                api(project(":shell"))
            }
        }
        commonTest {
            dependencies {
                implementation(kotlin("test"))
            }
        }
    }
}
