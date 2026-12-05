# Linux Self-Update Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let the Linux app find, verify and install a newer signed release from GitHub, then restart itself.

**Architecture:** Reuse the shared release parser with a Linux asset-name function. A Linux `SelfUpdate` object downloads the tarball and signature through `curl` or `wget`, verifies with `openssl`, extracts only `PairFree`, and swaps it beside the running program. The GTK host asks the app to quit; `main` starts the new binary with `--restarted`.

**Tech Stack:** Kotlin/Native, GTK 4/GIO, kotlinx-io, POSIX, `curl`/`wget`, `tar`, `openssl`.

**Spec:** `docs/superpowers/specs/2026-12-05-linux-self-update-design.md`

## Global Constraints

- Signature: ECDSA P-256 with SHA-256, 64 bytes, r then s.
- Asset: `PairFree-<version>-linux-x86_64.tar.gz` and `PairFree-<version>-linux-x86_64.tar.gz.sig`.
- HTTPS only; never install without a valid signature.
- Do not touch `$XDG_CONFIG_HOME/pairfree/PairFree.toml`.
- Do not add a native network or TLS dependency.

## Review Focus

- A release without `.sig`, a short signature, or a changed archive must leave the current program untouched.
- A read-only program folder must return a reason, not crash or partly replace the program.
- A missing `curl`/`wget`, `tar` or `openssl` must return a reason and keep **Open page** usable.
- The settings file must survive an update unchanged.
- A restart must not leave two copies fighting over the GTK application ID.

---

### Task 1: Linux release asset parsing

**Files:**
- Modify: `desktop/shell/src/commonMain/kotlin/Updates.kt`
- Test: `desktop/shell/src/commonTest/kotlin/UpdatesTest.kt`

**Interfaces:**
- Produces: `Updates.linuxProgramName(version: String): String`
- Produces: `Updates.parseLatest(text: String, assetName: (String) -> String): ReleaseInfo?`

- [ ] **Step 1: Write the failing test**

Add to `UpdatesTest`:

```kotlin
@Test
fun linuxReleaseFindsTheTarballAndItsSignature() {
    val release = Updates.parseLatest(
        """{"tag_name":"v0.24.0","assets":[
          {"name":"PairFree-0.24.0-linux-x86_64.tar.gz","browser_download_url":"https://example/tar"},
          {"name":"PairFree-0.24.0-linux-x86_64.tar.gz.sig","browser_download_url":"https://example/sig"}]}"""
    ) { Updates.linuxProgramName(it) }!!
    assertEquals("https://example/tar", release.programUrl)
    assertEquals("https://example/sig", release.signatureUrl)
}
```

- [ ] **Step 2: Run it and see it fail**

Run: `./gradlew -p desktop :shell:linuxX64Test --tests '*UpdatesTest*'`
Expected: compile error, `linuxProgramName` or the overload is missing.

- [ ] **Step 3: Implement the parser**

Keep the existing `parseLatest(text, extension)` behaviour and add the overload:

```kotlin
fun linuxProgramName(version: String) = "PairFree-$version-linux-x86_64.tar.gz"

fun parseLatest(text: String, extension: String = "exe"): ReleaseInfo? =
    parseLatest(text) { programName(extension) }

fun parseLatest(text: String, assetName: (String) -> String): ReleaseInfo? {
    // existing body, with `val name = assetName(version)`
}
```

- [ ] **Step 4: Run the test**

Run: `./gradlew -p desktop :shell:linuxX64Test --tests '*UpdatesTest*'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add desktop/shell/src/commonMain/kotlin/Updates.kt desktop/shell/src/commonTest/kotlin/UpdatesTest.kt
git commit -m "Updates: read the Linux release tarball"
```

### Task 2: Linux download, verify, extract and swap

**Files:**
- Create: `desktop/linux/src/linuxX64Main/kotlin/SelfUpdate.kt`
- Test: `desktop/linux/src/commonTest/kotlin/SelfUpdateTest.kt`

**Interfaces:**
- Consumes: `Updates.parseLatest`, `Updates.linuxProgramName`, `UpdateKey`, `programPath()`
- Produces: `SelfUpdate.fetchLatestRelease(): ReleaseInfo?`
- Produces: `SelfUpdate.install(release: ReleaseInfo): String?`
- Produces: `internal fun SelfUpdate.replaceProgram(executable: String, fresh: Path): String?`

- [ ] **Step 1: Write the failing replacement test**

```kotlin
@Test
fun replacesTheProgramAndKeepsTheOldCopy() {
    withFolder("replace") { dir ->
        val exe = Path(dir, "PairFree.kexe")
        val fresh = Path(dir, "fresh")
        write(exe, "old")
        write(fresh, "new")

        assertNull(SelfUpdate.replaceProgram(exe.toString(), fresh))

        assertEquals("new", read(exe))
        assertEquals("old", read(Path("$exe.old")))
    }
}
```

- [ ] **Step 2: Run it and see it fail**

Run: `CPATH=/usr/include/x86_64-linux-gnu:/usr/include ./gradlew -p desktop :linux:linuxX64Test --tests '*SelfUpdateTest*'`
Expected: compile error, `SelfUpdate` or `replaceProgram` is missing.

- [ ] **Step 3: Implement `SelfUpdate.kt`**

Add the object with these exact members:

```kotlin
internal object SelfUpdate {
    fun fetchLatestRelease(): ReleaseInfo?
    fun install(release: ReleaseInfo): String?
    internal fun replaceProgram(executable: String, fresh: Path): String?
}
```

`fetchLatestRelease` reads `Updates.LATEST_URL` with `curl -fsSL --proto =https --tlsv1.2` or `wget -qO-`, then parses with `Updates.parseLatest(text) { Updates.linuxProgramName(it) }`.

`install` checks `UpdateKey.present`, both URLs, `openssl` and `tar`; downloads to a `mkdtemp` folder; rejects a signature that is not 64 bytes; verifies with the same `asn1parse` + `dgst -sha256 -verify` calls as `tools/install_linux.sh`; extracts the top-level `PairFree` with `tar`; calls `replaceProgram`.

`replaceProgram` copies `fresh` to `<exe>.new`, `chmod 0755`, renames `<exe>` to `<exe>.old`, renames `.new` into place, and restores `.old` when the second rename fails. It returns short English reasons, or null.

- [ ] **Step 4: Run the test**

Run: `CPATH=/usr/include/x86_64-linux-gnu:/usr/include ./gradlew -p desktop :linux:linuxX64Test --tests '*SelfUpdateTest*'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add desktop/linux/src/linuxX64Main/kotlin/SelfUpdate.kt desktop/linux/src/commonTest/kotlin/SelfUpdateTest.kt
git commit -m "Linux: download and verify a signed update"
```

### Task 3: Wire the Linux host and restart

**Files:**
- Modify: `desktop/linux/src/linuxX64Main/kotlin/AppWindow.kt`
- Modify: `desktop/linux/src/linuxX64Main/kotlin/Platform.kt`
- Modify: `desktop/app/src/linuxX64Main/kotlin/Main.kt`

**Interfaces:**
- Consumes: `SelfUpdate.fetchLatestRelease`, `SelfUpdate.install`
- Produces: `internal fun requestRestartAfterUpdate()`
- Produces: `internal fun takeRestartAfterUpdate(): Boolean`
- Produces: `internal fun restartUpdatedProgram(): Boolean`

- [ ] **Step 1: Enable the host**

In `LinuxHost`:

```kotlin
override val canInstallUpdates: Boolean get() = UpdateKey.present
override val canCheckUpdates: Boolean get() = true
override fun fetchLatestRelease() = SelfUpdate.fetchLatestRelease()
override fun installUpdate(release: ReleaseInfo): String? {
    val why = SelfUpdate.install(release)
    if (why == null) {
        requestRestartAfterUpdate()
        runOnUi { State.gtkApp?.let { g_application_quit(it.reinterpret()) } }
    }
    return why
}
```

- [ ] **Step 2: Add the restart flag and start helper**

In `Platform.kt`, use an `AtomicInt` for `requestRestartAfterUpdate` / `takeRestartAfterUpdate`, and add:

```kotlin
internal fun restartUpdatedProgram(): Boolean {
    val exe = programPath() ?: return false
    return launchProgram(listOf(exe, "--restarted"))
}
```

- [ ] **Step 3: Restart after GTK returns**

In `Main.kt`, after `runAppWindow(...)`:

```kotlin
if (io.github.omegadestroyer.pairfree.linux.takeRestartAfterUpdate()) {
    io.github.omegadestroyer.pairfree.linux.restartUpdatedProgram()
}
```

- [ ] **Step 4: Compile the Linux app**

Run: `CPATH=/usr/include/x86_64-linux-gnu:/usr/include ./gradlew -p desktop :app:linkDebugExecutableLinuxX64`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit**

```bash
git add desktop/linux/src/linuxX64Main/kotlin/AppWindow.kt desktop/linux/src/linuxX64Main/kotlin/Platform.kt desktop/app/src/linuxX64Main/kotlin/Main.kt
git commit -m "Linux: enable update checks and restart after an update"
```

### Task 4: Documentation

**Files:**
- Modify: `docs/LINUX.md`
- Modify: `README.md`
- Modify: `docs/DESKTOP.md`

- [ ] **Step 1: Rewrite the Linux Updates section**

Say that Linux now asks once, checks when allowed, verifies the tarball's signature, replaces only the program, and restarts. Keep the note that a root-owned install cannot be replaced in place and that the release page remains available.

- [ ] **Step 2: Remove the "no update check" claims**

Update `README.md` line 44 and the "Left out for now" sentence, and `docs/DESKTOP.md` section 6 to mention the Linux tarball swap beside the Windows EXE swap.

- [ ] **Step 3: Run the docs tests**

Run: `python -m unittest discover -s tools -p 'test_doc_gaps.py'` and `python -m unittest discover -s tools -p 'test_device_pages.py'`
Expected: PASS.

- [ ] **Step 4: Commit**

```bash
git add README.md docs/LINUX.md docs/DESKTOP.md
git commit -m "Docs: Linux checks for and installs updates"
```

### Task 5: Full verification

- [ ] **Step 1: Run the shell tests**

Run: `./gradlew -p desktop :shell:linuxX64Test`
Expected: PASS.

- [ ] **Step 2: Run the Linux native tests**

Run: `CPATH=/usr/include/x86_64-linux-gnu:/usr/include ./gradlew -p desktop :linux:linuxX64Test`
Expected: PASS.

- [ ] **Step 3: Run the Python tools tests**

Run: `python -m unittest discover -s tools`
Expected: PASS.

- [ ] **Step 4: Check the final diff**

Run: `git diff --check origin/main...HEAD`
Expected: no output.
