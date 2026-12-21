// PairFree's desktop program: one executable per system, holding the shared code of every brand, the toolkit and that system's Bluetooth.

plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

val isLinuxHost = System.getProperty("os.name").startsWith("Linux", ignoreCase = true)

// Debian and Ubuntu keep GTK 4 in /usr/lib/x86_64-linux-gnu, which the Kotlin/Native linker does not search by itself.
val gtkLibraryDir = if (isLinuxHost) {
    providers.exec {
        commandLine("pkg-config", "--variable=libdir", "gtk4")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim()
} else {
    ""
}

// The program's icon (PairFree.ico, made by tools/gen_app_icon.py) goes into the Windows EXE as a resource, compiled with the windres of the
// toolchain Kotlin/Native downloads, so Explorer and the taskbar show PairFree's icon instead of the default one.
val iconObject = layout.buildDirectory.file("icon/PairFree_res.o")
val compileIcon = tasks.register<Exec>("compileIcon") {
    val windres = File(System.getProperty("user.home"), ".konan/dependencies").listFiles().orEmpty()
        .filter { it.name.startsWith("msys2-mingw-w64") }
        .map { File(it, "bin/windres.exe") }
        .firstOrNull { it.exists() }
    inputs.files("PairFree.rc", "PairFree.ico")
    outputs.file(iconObject)
    onlyIf { windres != null }
    doFirst { iconObject.get().asFile.parentFile.mkdirs() }
    workingDir = projectDir
    commandLine(windres?.absolutePath ?: "windres", "-i", "PairFree.rc", "-O", "coff", "-o", iconObject.get().asFile.absolutePath)
}

kotlin {
    mingwX64 {
        binaries {
            executable {
                entryPoint = "io.github.omegadestroyer.pairfree.app.main"
                baseName = "PairFree"
                // A window program: no console opens with it.
                linkerOpts("-Wl,--subsystem,windows", "-lwinmm", "-lole32", iconObject.get().asFile.absolutePath)
                linkTaskProvider.configure { dependsOn(compileIcon) }
            }
        }
    }

    linuxX64 {
        binaries {
            executable {
                entryPoint = "io.github.omegadestroyer.pairfree.app.main"
                baseName = "PairFree"
                // Same host-linker accommodations as :linux: the GTK/BlueZ/GIO shared libs pull in symbols
                // newer than the Kotlin/Native toolchain's glibc stubs, and platform.posix drags in -lcrypt/-lresolv.
                linkerOpts("-Wl,--allow-shlib-undefined", "-Wl,--as-needed", "-L/usr/lib64", "-L/usr/lib",
                    *(if (gtkLibraryDir.isNotEmpty()) arrayOf("-L$gtkLibraryDir") else emptyArray()))
            }
        }
    }

    linuxArm64 {
        binaries {
            executable {
                entryPoint = "io.github.omegadestroyer.pairfree.app.main"
                baseName = "PairFree"
                linkerOpts("-Wl,--allow-shlib-undefined", "-Wl,--as-needed", "-L/usr/lib64", "-L/usr/lib",
                    *(if (gtkLibraryDir.isNotEmpty()) arrayOf("-L$gtkLibraryDir") else emptyArray()))
            }
        }
    }

    sourceSets {
        val mingwX64Main by getting {
            dependencies {
                implementation(project(":windows"))
            }
        }
        val linuxMain by creating {
            dependsOn(commonMain.get())
        }
        val linuxX64Main by getting { dependsOn(linuxMain) }
        val linuxArm64Main by getting { dependsOn(linuxMain) }
        linuxMain.dependencies {
            implementation(project(":linux"))
        }
    }
}
