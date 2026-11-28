// Linux-specific desktop integration lives here; shared screens and device logic stay in :ui and :core.

plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

val isLinuxHost = System.getProperty("os.name").startsWith("Linux", ignoreCase = true)
val buildsLinuxModule = gradle.startParameter.taskNames.any { task ->
    task.contains(":linux:") || task in setOf("build", "check", "assemble", "test")
}
val gioIncludeFlags = if (isLinuxHost && buildsLinuxModule) {
    providers.exec {
        commandLine("pkg-config", "--cflags-only-I", "gio-2.0")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim().split(Regex("\\s+")).filter { it.startsWith("-I") }
} else {
    emptyList()
}
val gioLibraryDir = if (isLinuxHost && buildsLinuxModule) {
    providers.exec {
        commandLine("pkg-config", "--variable=libdir", "gio-2.0")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim()
} else {
    ""
}
val bluezIncludeFlags = if (isLinuxHost && buildsLinuxModule) {
    providers.exec {
        commandLine("pkg-config", "--cflags-only-I", "bluez")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim().split(Regex("\\s+")).filter { it.startsWith("-I") }
} else {
    emptyList()
}
val bluezIncludeDir = if (isLinuxHost && buildsLinuxModule) {
    providers.exec {
        commandLine("pkg-config", "--variable=includedir", "bluez")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim()
} else {
    ""
}
val bluezLibraryDir = if (isLinuxHost && buildsLinuxModule) {
    providers.exec {
        commandLine("pkg-config", "--variable=libdir", "bluez")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim()
} else {
    ""
}
val bluezCompilerOpts = listOfNotNull(bluezIncludeDir.takeIf(String::isNotEmpty)?.let { "-I$it" }) + bluezIncludeFlags

kotlin {
    linuxX64 {
        if (isLinuxHost) {
            binaries.all {
                if (gioLibraryDir.isNotEmpty()) linkerOpts("-L$gioLibraryDir")
                if (bluezLibraryDir.isNotEmpty()) linkerOpts("-L$bluezLibraryDir")
            }
            compilations.getByName("main").cinterops {
                create("gio") {
                    defFile(project.file("src/nativeInterop/cinterop/gio.def"))
                    compilerOpts(*gioIncludeFlags.toTypedArray())
                }
                create("bluez") {
                    defFile(project.file("src/nativeInterop/cinterop/bluez.def"))
                    compilerOpts(*bluezCompilerOpts.toTypedArray())
                }
            }
        }
    }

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
