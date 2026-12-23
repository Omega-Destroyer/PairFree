// The desktop apps' shared shell code: what the desktop systems all need and Android does not (the settings file, the strings
// table, the looks), written once in common Kotlin (docs/DESKTOP.md). Only the OS calls live in desktop/windows, desktop/linux and,
// later, desktop/macos.

plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

apply(from = "tables.gradle.kts")
apply(from = "looks.gradle.kts")
apply(from = "art.gradle.kts")

// A fork's builds check the fork's releases, not upstream's. GitHub Actions sets GITHUB_REPOSITORY; PAIRFREE_UPDATE_REPOSITORY overrides it.
val updateRepository = providers.environmentVariable("PAIRFREE_UPDATE_REPOSITORY")
    .orElse(providers.environmentVariable("GITHUB_REPOSITORY"))
    .orElse("Omega-Destroyer/PairFree")
val generateUpdateRepository = tasks.register("generateUpdateRepository") {
    val repository = updateRepository
    val output = layout.buildDirectory.dir("generated/update-repository")
    inputs.property("repository", repository)
    outputs.dir(output)
    doLast {
        val value = repository.get()
        if (!Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+").matches(value)) {
            throw GradleException("PAIRFREE_UPDATE_REPOSITORY must be owner/name, not $value")
        }
        val file = output.get().file("io/github/omegadestroyer/pairfree/shell/UpdateRepository.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            "package io.github.omegadestroyer.pairfree.shell\n\n" +
                "internal const val UPDATE_REPOSITORY = \"$value\"\n",
            Charsets.UTF_8,
        )
    }
}

kotlin {
    mingwX64()
    linuxX64()
    linuxArm64()

    sourceSets {
        commonMain {
            kotlin.srcDir(files(layout.buildDirectory.dir("generated/update-repository")).builtBy(generateUpdateRepository))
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
