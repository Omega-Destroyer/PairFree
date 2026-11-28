// Linux-specific desktop integration lives here; shared screens and device logic stay in :ui and :core.

plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    linuxX64()

    sourceSets {
        commonMain {
            dependencies {
                api(project(":ui"))
            }
        }
        commonTest {
            dependencies {
                implementation(kotlin("test"))
            }
        }
    }
}
