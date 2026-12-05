# Linux self-update

## Intent

Linux should offer the same update check as Windows: ask once on first run, check GitHub's latest release when allowed or when **Check now** is pressed, and install a newer release from inside the app.

## Goals

- Find the Linux release asset, `PairFree-<version>-linux-x86_64.tar.gz`, and its `.sig`.
- Download both over HTTPS, check the signature against the embedded release key, and install only when it matches.
- Replace the running program without touching settings, then restart it.
- Work for a portable run and for an installation in `~/.local/bin`.
- Report a clear reason when the program cannot be replaced, for example a root-owned `/usr/bin` copy.

## Non-goals

- Installing distribution packages or running `sudo`.
- Updating the desktop entry, icon, uninstaller or README. Only the program changes.
- Adding a new network or TLS library to the program.

## Constraints

- Release signature: ECDSA P-256 with SHA-256, 64 bytes, r then s, the same key and format as Windows.
- The release tarball contains `PairFree`, `pairfree.desktop`, `pairfree.png`, `install.sh`, `README.txt` and `LICENSE` at its top level.
- The app already depends on GTK 4, GIO, BlueZ and Cairo. `curl` or `wget`, `tar` and `openssl` are the tools the Linux installer already uses.
- Settings live in `$XDG_CONFIG_HOME/pairfree/PairFree.toml` and must never be touched.

## Approaches

1. **Replace only the executable from the signed tarball (chosen).** Download the tarball and `.sig`, verify with `openssl`, extract only `PairFree`, write `<exe>.new`, rename the old program to `<exe>.old`, move the new one into place, quit GTK, then start the new program with `--restarted`. This works for portable and `~/.local` copies and fails cleanly when the program's folder is not writable.
2. **Run `install.sh --no-deps` from the extracted release.** It also refreshes the menu entry, icon and uninstaller, but it is more invasive and can need `sudo`, so it does not belong behind an in-app button.
3. **Check only and open the release page.** Simple, but not self-update.

## Design

- `Updates` gains `linuxProgramName(version)` and an overload of `parseLatest` that takes an asset-name function. The existing Windows behaviour stays the default.
- A new `desktop/linux/src/linuxX64Main/kotlin/SelfUpdate.kt` owns the download, signature check, extraction and swap. It uses the existing `capture`, `hasProgram` and `programPath` helpers.
- `LinuxHost` reports `canCheckUpdates = true`, `canInstallUpdates = UpdateKey.present`, fetches through `SelfUpdate`, and asks GTK to quit after a successful install.
- `main` checks a restart flag after `runAppWindow` returns and starts the new program with `--restarted`. `afterUpdateCleanUp` then removes the `.old` copy.
- Errors are short English reasons, as on Windows; the existing `desktop_update_failed` string wraps them.

## Failure modes

- No release key: the update check still runs, but the install button is hidden.
- No `curl`/`wget`, `tar` or `openssl`: installation stops with a reason; the release page stays available.
- Download or signature mismatch: nothing is replaced.
- Program folder not writable: nothing is replaced; the user is told to use the installer or the release page.
- Restart fails: the old process has already ended; the user starts the new program normally.
