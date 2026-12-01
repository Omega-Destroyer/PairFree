// The desktop build: Windows app plus shared Linux target, kept separate from Android's reproducible build.
// It compiles the same protocol sources as Android does.
// Run it with Android's wrapper: from android/, `gradlew.bat -p ..\desktop <task>`.
pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
    }
    // One list of versions for both builds.
    versionCatalogs {
        create("libs") {
            from(files("../android/gradle/libs.versions.toml"))
        }
    }
}

rootProject.name = "PairFreeDesktop"
include(":protocol", ":core", ":shell", ":ui", ":windows", ":linux", ":app", ":spike")
