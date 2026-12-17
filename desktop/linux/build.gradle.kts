// Linux-specific desktop integration lives here; shared screens and device logic stay in :ui and :core.

plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

val isLinuxHost = System.getProperty("os.name").startsWith("Linux", ignoreCase = true)
val buildsLinuxModule = gradle.startParameter.taskNames.any { task ->
    task.contains(":linux:") || task.contains(":app:") || task.contains("LinuxX64") || task.contains("LinuxArm64") ||
        task in setOf("build", "check", "assemble", "test")
}
val gioIncludeFlags = if (isLinuxHost && buildsLinuxModule) {
    providers.exec {
        commandLine("pkg-config", "--cflags-only-I", "gio-2.0", "gio-unix-2.0")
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
// GTK 4 is what the window draws and takes input with; its headers come from pkg-config (the libraries are in the .def file).
// cairo's own include directory goes with them: pkg-config drops -I/usr/include from a module's flags as a default, and this
// toolchain's default search path is its own sysroot, where the host's cairo/cairo.h does not live.
val cairoIncludeDir = if (isLinuxHost && buildsLinuxModule) {
    providers.exec {
        commandLine("pkg-config", "--variable=includedir", "cairo")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim()
} else {
    ""
}
val gtkLibraryDir = if (isLinuxHost && buildsLinuxModule) {
    providers.exec {
        commandLine("pkg-config", "--variable=libdir", "gtk4")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim()
} else {
    ""
}
val gtkIncludeFlags = listOfNotNull(cairoIncludeDir.takeIf(String::isNotEmpty)?.let { "-I$it" }) +
    if (isLinuxHost && buildsLinuxModule) {
        providers.exec {
            commandLine("pkg-config", "--cflags-only-I", "gtk4")
            isIgnoreExitValue = true
        }.standardOutput.asText.get().trim().split(Regex("\\s+")).filter { it.startsWith("-I") }
    } else {
        emptyList()
    }

kotlin {
    fun org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget.pairFreeLinux() {
        if (!isLinuxHost || !buildsLinuxModule) return
        binaries {
            // The command-line check of BlueZ, SDP and RFCOMM (Diag.kt), so the hardware path can be retried
            // without the app or a window.
            executable {
                entryPoint = "io.github.omegadestroyer.pairfree.linux.main"
                baseName = "pairfree-linux-diag"
            }
        }
        binaries.all {
            if (gioLibraryDir.isNotEmpty()) linkerOpts("-L$gioLibraryDir")
            if (bluezLibraryDir.isNotEmpty()) linkerOpts("-L$bluezLibraryDir")
            if (gtkLibraryDir.isNotEmpty()) linkerOpts("-L$gtkLibraryDir")
            // Two host-linker accommodations, both needed to build and run anything on this system:
            //
            // - The Kotlin/Native toolchain resolves -lc against its bundled glibc 2.19 stubs, while the
            //   system's libbluetooth.so (like other host libraries) may ask for a newer glibc symbol, e.g.
            //   __isoc23_strtol@GLIBC_2.38 on glibc >= 2.38. ld.lld's --no-allow-shlib-undefined rejects that
            //   although the libc which loads the library at runtime always provides its own requirements.
            //   Let a shared library's dependencies be resolved by the runtime loader; the program's own
            //   glibc baseline stays the toolchain's.
            // - platform.posix asks every native binary for -lcrypt and -lresolv, which nothing here calls.
            //   Without --as-needed they land in DT_NEEDED, and this host (glibc 2.44) ships libcrypt.so.2
            //   only, so the binary would not start. Dropping the unused libraries is also what a released
            //   Linux binary should do; a library that is genuinely used stays, and one dropped by mistake
            //   fails the link loudly rather than at run time.
            linkerOpts("-Wl,--allow-shlib-undefined", "-Wl,--as-needed")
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
            create("gtk4") {
                defFile(project.file("src/nativeInterop/cinterop/gtk4.def"))
                compilerOpts(*gtkIncludeFlags.toTypedArray())
            }
        }
    }

    linuxX64 { pairFreeLinux() }
    linuxArm64 { pairFreeLinux() }

    sourceSets {
        val linuxMain by creating {
            dependsOn(commonMain.get())
        }
        val linuxX64Main by getting { dependsOn(linuxMain) }
        val linuxArm64Main by getting { dependsOn(linuxMain) }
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
