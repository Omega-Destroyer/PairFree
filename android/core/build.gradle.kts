import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// What the app does that is not a screen and not Android: the brands (their specs and drivers), the connection, the equalizer's
// logic and the capture analysis. Plain Kotlin, which the desktop build (desktop/core) compiles from these very folders for
// Windows and macOS (docs/DESKTOP.md). Keep it free of android.*, androidx.* and java.* imports; what the system provides
// comes in through the interfaces `Transport`, `TextStore`, `PlatformInfo` and `ControlLink`.

plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}

dependencies {
    api(project(":protocol"))
    api(libs.coroutines.core)
    api(libs.kotlinx.io.core)
    api(libs.kotlinx.serialization.json)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

// Phase 0 of the settings-rows cleanup (docs/ROWS_CLEANUP.md): the desktop's generated copy of the Android words lookups runs here, on the JVM, to write and
// check the golden snapshot. Removed with the legacy tables in phase 3.
val legacyWords = tasks.register<Copy>("legacyWords") {
    from(rootProject.layout.projectDirectory.dir("../desktop/shell/src/commonMain/kotlin")) {
        include("SettingWords.kt", "BrandRows.kt", "JabraLabels.kt")
    }
    into(layout.buildDirectory.dir("legacy-words"))
}
kotlin.sourceSets.test { kotlin.srcDir(legacyWords) }

tasks.test {
    useJUnitPlatform()
    systemProperty("golden.dir", layout.projectDirectory.dir("src/test/resources/rows").asFile.absolutePath)
    systemProperty("golden.write", providers.gradleProperty("goldenWrite").orElse("").get())
}
