# PairFree for Linux

PairFree for Linux is the same program as PairFree for Windows, drawn with GTK 4 in a window made for a mouse. It was asked for in
[issue #59](https://github.com/Omega-Destroyer/PairFree/issues/59), was contributed by [@YoannDev90](https://github.com/YoannDev90) ([pull request #94](https://github.com/Omega-Destroyer/PairFree/pull/94)) and comes with 0.23.0. Its Bluetooth covers both kinds of
channel earbuds use — the classic serial one and Bluetooth LE's command services — but a few models and features are not there yet. This page says which,
so nothing is a surprise.

## Needs

- A Linux desktop with BlueZ, which every mainstream distribution has. Pair the earbuds in the system's own Bluetooth settings first: PairFree works with
  the devices the system already knows, and pairs nothing itself.
- GTK 4 and BlueZ's development files to build it, found with `pkg-config` under the names `gtk4`, `gio-2.0`, `gio-unix-2.0`, `cairo` and `bluez` — on Debian or Ubuntu
  `sudo apt install pkg-config libgtk-4-dev libglib2.0-dev libcairo2-dev libbluetooth-dev`, on Fedora `pkgconf gtk4-devel glib2-devel cairo-devel bluez-libs-devel`.
- Java 17 or newer to run the build. The Kotlin/Native toolchain is downloaded the first time you build.
- For the hearing, seal and fit tests' tones: `paplay`, `pw-play` or `aplay`. The hearing and seal tests also need `pactl` (version 15 or newer,
  usually in the package `pulseaudio-utils`; it works with PipeWire too): a test turns the volume to the top and puts it back after, and without
  `pactl` PairFree does not start one.
- `zenity` or `kdialog` to import and export equalizer profiles.

## Getting it

Download `PairFree-<version>-linux-x86_64.tar.gz` from the [releases page](https://github.com/Omega-Destroyer/PairFree/releases/latest), unpack it and run
`./PairFree` in the folder. `./install.sh` checks the libraries the program needs and offers to install the missing ones with the distribution's own
package manager (`apt-get` on Debian and Ubuntu, `dnf` or `yum` on Fedora and RHEL, `zypper` on openSUSE, `pacman` on Arch; any other distribution is told what is missing
and left to install it itself), then copies PairFree to `~/.local` with an icon and a menu entry (no root needed). `./install.sh --check` only reports,
`--system` installs into `/usr/local` instead (it uses `sudo` for the files only when the folders are not yours to write), `--uninstall` removes it again
(the installer leaves a copy of itself as `pairfree-uninstall` beside the program, so `~/.local/bin/pairfree-uninstall --uninstall` works whatever the prefix).

**The package step runs `sudo`.** When libraries are missing, the installer names the packages and asks first; if you say yes (or pass `--yes`) it runs
`sudo apt-get install -y ...` (Debian, Ubuntu), `sudo dnf install -y ...` (or `yum`), `sudo zypper --non-interactive install ...` or `sudo pacman -S --noconfirm --needed ...`, as root. Say no, or
use `--no-deps`, and no package is touched; the command is printed so you can run it yourself.

**The AppImage needs nothing installed.** `PairFree-<version>-linux-x86_64.AppImage` from the [releases page](https://github.com/Omega-Destroyer/PairFree/releases/latest)
carries GTK 4, BlueZ, Cairo and the rest of the libraries the program links to, so it runs on a distribution without the development packages. Make it
executable and run it:

```
chmod +x PairFree-<version>-linux-x86_64.AppImage
./PairFree-<version>-linux-x86_64.AppImage
```

It is built on Ubuntu 22.04, so it needs glibc 2.35 or newer; the tarball is the choice for a system older than that. The AppImage is not sandboxed: it
uses the system's BlueZ service and writes its settings to `~/.config/pairfree/`. PairFree's own **Install and restart** button updates it: it
downloads the new AppImage and its `.sig`, checks the signature against the release key the program carries, and replaces the AppImage file. Gear
Lever and AppImageUpdate can also update it from the `.zsync` file published beside it, but they do not check the `.sig`, so the button is the
checked route.

The same installer runs from the upstream repository without unpacking anything first:

```
curl -fsSL https://raw.githubusercontent.com/Omega-Destroyer/PairFree/v0.45.0/tools/install_linux.sh | sh
```

The address names a release's tag, not `main`: the installer you run is the one that release was made with (change the version in it to install another
release). With no `PairFree` beside it, it downloads that release's `PairFree-<version>-linux-x86_64.tar.gz` and its `.sig` from the GitHub release files
(it needs `curl` or `wget`, `tar` and `openssl`; `openssl` is needed only for this download, almost every desktop has it, and when it is missing the installer offers to install its package with apt-get, dnf, yum, zypper or pacman, after your yes or with `--yes`, and otherwise prints the command and stops: the check is never skipped), **checks the signature against PairFree's release key before it unpacks or installs anything**, and
refuses, with a message, when the signature is missing, is not 64 bytes or does not match. It is the same key and the same signature file as the Windows
program's update check (ECDSA with P-256 and SHA-256, 64 bytes, r then s), so every release now publishes the tarball's signature too, next to the EXE's
`PairFree.exe.sig`. Then it does the same checks and the same installation. Options go after `sh -s --`, so `... | sh -s -- --check` reports on an unpacked release only
(it never downloads), `... | sh -s -- --uninstall` removes PairFree again, and `... | sh -s -- --system` installs into `/usr/local`. To check a downloaded
file by hand: `sh install.sh --verify PairFree-<version>-linux-x86_64.tar.gz` (reads the `.sig` beside it).

It is a 64-bit program built on Fedora and linked to GTK 4, BlueZ and
Cairo, so those libraries must be installed (every mainstream desktop has them); nothing is installed system-wide unless you ask for it. The file's
SHA-256 is in the release notes. Nobody has tried a release build on real earbuds on every distribution: if it will not start, say which
distribution and what it printed in a [new issue](https://github.com/Omega-Destroyer/PairFree/issues).

## Flatpak

Not published yet (issues [#111](https://github.com/Omega-Destroyer/PairFree/issues/111) and
[#523](https://github.com/Omega-Destroyer/PairFree/issues/523)). Once it is on Flathub, the install command will be:

```
flatpak install flathub io.github.omega_destroyer.PairFree
```

A manifest, desktop file, AppStream metainfo and icon are in `flatpak/` and build with `flatpak-builder`, checked against
`org.gnome.Platform`/`org.gnome.Sdk` 50 in a container (2026-12-26), but it packages a release binary already built on the machine
(`flatpak/PairFree`, not committed) rather than building from source: Flathub's offline build servers need Gradle's and Kotlin/Native's
downloads pinned as the manifest's own `sources:`, which is separate work the manifest's comments describe. It needs the owner's own GitHub
account to actually submit, which has not been done.

**What works inside the sandbox and what does not**, checked with `flatpak-builder --run` and a small test program:
Bluetooth LE command services (GATT: JBL's gatt models, Sennheiser's and Baseus' LE-only products, Skullcandy's Qualcomm models) reach BlueZ
over `--system-talk-name=org.bluez` alone, the same D-Bus-handed file descriptor the Linux build already uses for them
(`LinuxGatt.kt`). Classic serial Bluetooth (RFCOMM, which most brands use) used to open a raw `AF_BLUETOOTH` socket directly
(`LinuxRfcommLink.kt`) plus its own SDP lookup over a second such socket (`LinuxSdp.kt`), and Flatpak's sandbox refused that outright
(`errno 97`, unaffected by `--device=all`; there is no permission for it). Fixed (2026-12-26): `LinuxRfcommLink.kt` now opens the channel by
registering PairFree as a BlueZ `Profile1` and calling `Device1.ConnectProfile` (`LinuxProfile.kt`); BlueZ does the SDP search itself and
hands over the already-connected socket as a Unix file descriptor over D-Bus, the same mechanism `LinuxGatt.kt` already used for GATT. No raw
`AF_BLUETOOTH` socket is opened on this path any more, and no new Flatpak permission is needed — the same `--system-talk-name=org.bluez` as
every other BlueZ call. This was checked three ways: the existing `:linuxX64Test` suite still passes; a private D-Bus bus with a Python stub
standing in for BlueZ's `ProfileManager1`/`Device1`/`ObjectManager` (including real Unix-fd passing) exercised the whole
`RegisterProfile → ConnectProfile → NewConnection` round trip outside any sandbox and it worked end to end; and inside an actual
`flatpak-builder --run` sandbox, calling `RegisterProfile` on `org.bluez` reached the real system bus and came back a bus-level
`ServiceUnknown` (there is no real bluetoothd in the container this was tried in) rather than any sandbox- or seccomp-level refusal — the
same signal the GATT check above used. None of this was tried against real earbuds or a real `bluetoothd`; `LinuxSdp.kt`'s own raw SDP socket
stays only for `pairfree-linux-diag`'s standalone `channel` check, which is not on any brand's connect path and is not expected to work
inside this Flatpak (by design, not a gap). Helper programs the Linux build shells out
to (`zenity`/`kdialog` for the equalizer's import and export, `paplay`/`pactl` for the hearing, seal and fit tests, `xdg-open` for links, the
desktop's own Bluetooth settings panel) are not on the sandbox's `$PATH` and so do not start yet either; a later change to run them through
`flatpak-spawn --host`, or for links through the portal GIO already supports, is noted in the manifest but not made. The update check and
**Install and restart** button are hidden under Flatpak (`Platform.kt`'s `runningFromFlatpak()`): the manifest asks for no general network, and
Flatpak's own update mechanism supersedes PairFree's GitHub check once this is published.

## Building it

From the repository, the Android Gradle wrapper builds the program (`-p ../desktop` points it at the desktop build):

```
cd android
./gradlew -p ../desktop :app:linkDebugExecutableLinuxX64
```

Then run it from the repository root:

```
./desktop/app/build/bin/linuxX64/debugExecutable/PairFree.kexe
```

`:app:linkReleaseExecutableLinuxX64` makes the optimised one, in `releaseExecutable/` beside it.

The AppImage is made from that executable with `tools/package_appimage.py`; build it on the oldest distribution the release supports, because the
bundled libraries must not need a newer glibc:

```
python tools/package_appimage.py \
  desktop/app/build/bin/linuxX64/releaseExecutable/PairFree.kexe 0.30.0 out --arch x86_64
```

The script downloads pinned `linuxdeploy` and `appimagetool` releases (or uses `--linuxdeploy` and `--appimagetool`), bundles GTK 4's schemas, the
Adwaita PNG icons and GdkPixbuf's loaders, copies the copyright files of every bundled Debian package into `usr/share/licenses/pairfree`, and writes
`PairFree-<version>-linux-x86_64.AppImage`, its `.zsync`, a CycloneDX SBOM and `THIRD-PARTY.md`. `--arch aarch64` builds the ARM64 AppImage, with
`desktop/app/build/bin/linuxArm64/releaseExecutable/PairFree.kexe`; the update information and the file name carry that architecture. The update
information points at `GITHUB_REPOSITORY` (or `--repo owner/name`), so a fork's build updates from the fork rather than from upstream. It needs
`libgdk-pixbuf2.0-bin` for `gdk-pixbuf-query-loaders`, `zsync` for `zsyncmake`, and Pillow for the icon. It refuses to finish without a `.zsync`:
an AppImage without one cannot be updated.

`tools/check_glibc.py squashfs-root --max 2.35` checks the extracted bundle. CI's `appimage` job does this on Ubuntu 22.04 and checks that the
extracted program has no missing library. Before a release, start the AppImage under Xvfb and in a minimal Ubuntu 22.04 container (the checklist below).

## Releasing an AppImage
The owner builds, signs and uploads the AppImage by hand with the rest of the release; the signing key never goes into GitHub (no workflow signs or
publishes a release). From a fresh clone of the tag, in the Linux build image (as for the tarball):

1. `:app:linkReleaseExecutableLinuxX64`, then `python tools/package_appimage.py PairFree.kexe X.Y.Z OUT --repo Omega-Destroyer/PairFree`.
2. `tools/check_glibc.py` on the extracted bundle (`--appimage-extract`, then `--max 2.35`), `ldd` on the extracted program, and a start under Xvfb
   and in a minimal Ubuntu 22.04 container.
3. `python tools/release_signing.py sign PairFree-X.Y.Z-linux-x86_64.AppImage --private <release key>`, then `... verify` on the same file.
4. Upload the AppImage, its `.sig` and `.zsync` to the release, and add the AppImage's SHA-256 to the notes. The SBOM (`.cdx.json`) and `THIRD-PARTY.md` are
   not uploaded: the AppImage carries the bundled packages' licence files itself, and the release's file list stays short.
5. The notes start with a download table: one link each for Android, Windows, the Linux AppImage and the Linux tarball.

The ARM64 AppImage (`--arch aarch64`, target `linuxArm64`) is not part of the checklist: Kotlin/Native's Linux ARM64 link has not been shown to work
here (issue #388), so build it only on an ARM64 machine, and say in the notes that it is untried. `PAIRFREE_UPDATE_REPOSITORY=owner/name` overrides the
repository the built program checks for updates (it defaults to `GITHUB_REPOSITORY`, then to `Omega-Destroyer/PairFree`).

The Linux tests need the same headers, plus the multiarch include folder on Debian and Ubuntu (Kotlin/Native's clang does not search it by itself):

```
CPATH=/usr/include/x86_64-linux-gnu:/usr/include ./gradlew -p ../desktop :linux:linuxX64Test
```

CI runs them in the `linux-native` job, on Ubuntu 22.04 with GTK 4 and BlueZ installed.

## What it does

The same screens as the Android and Windows apps: **Home** (battery and noise control), **Sound** (the equalizer with its profiles, import and export, and
the hearing test), **Controls** (touch controls), **Device** (the earbuds' own settings and the report to paste into an issue) and **Settings**, in the same
looks. The tray icon appears in the system tray (any StatusNotifier host) with the battery and a menu. Closing the window keeps PairFree in the tray,
unless Settings says to close the app. Stock GNOME shows no tray icons without an extension (AppIndicator and KStatusNotifierItem Support); without a
tray, closing the window ends PairFree. The settings are one readable file, `PairFree.toml`, in `~/.config/pairfree/` (or `$XDG_CONFIG_HOME/pairfree/`). The **System** look follows the
desktop's dark or light preference, with a blue accent.

GTK 4 draws it, so it runs on Wayland and on X11 alike.

## Bluetooth

PairFree reaches the earbuds over two kinds of channel, and Linux has both:

- **The classic serial channel**, which most brands use: BlueZ gives the service's RFCOMM channel from SDP and PairFree opens it.
- **Bluetooth LE command services (GATT)**: BlueZ connects to the device and hands PairFree the command service's notifications and writes. This is what
  JBL's gatt models speak. The JBL Endurance Peak 4 has been tried on real earbuds on Linux: batteries, noise control and the rest, live.
- **The scan for LE adverts**, through BlueZ discovery: it finds the LE side of JBL, Sennheiser and Baseus models whose classic address does not answer,
  and Skullcandy's Qualcomm models. The scan needs the Bluetooth adapter's discovery to be allowed; PairFree starts it only while it is looking.

What is not there yet:

- **QCY's channel.** QCY earbuds cannot be opened: their protocol is read one characteristic at a time, which this build does not do yet. PairFree
  says it **could not open** the earbuds.
- **AirPods and the Beats on Apple's chips**, as on Windows: their settings channel is Apple's, and PairFree has no Linux implementation of it.
- **Bose over USB-C**, which is Windows-only.

## Updates

On the first run PairFree asks once whether it may look for updates on GitHub; **Check now** in About always asks again. In the tarball, it reads the latest
release from `api.github.com`, downloads `PairFree-<version>-linux-x86_64.tar.gz` and its `.sig`, checks the signature against the release key
carried in the program, and replaces only the program beside the running copy. The tarball must have the release layout, `PairFree-<version>/PairFree`;
any other layout is refused. Settings in `$XDG_CONFIG_HOME/pairfree/PairFree.toml` are not touched, and the program restarts itself.

An AppImage is mounted read-only, so there the swap replaces the AppImage file itself (`$APPIMAGE`): PairFree downloads
`PairFree-<version>-linux-<arch>.AppImage` and its `.sig`, checks the signature with the same key, and restarts from the new file. Gear Lever and
AppImageUpdate, which use the `.zsync` and do not check the signature, are optional.

For the tarball, the swap needs write access to the program's folder. A copy in `/usr/bin` or `/usr/local/bin` owned by root cannot be replaced from the window;
use the installer or get the new version from the [releases page](https://github.com/Omega-Destroyer/PairFree/releases/latest) yourself. The check
needs `curl` or `wget`, `tar` and `openssl`, the same tools the installer uses. If one is missing, PairFree says why and leaves the release page
available.

The installer's own network use is only the two release files named above, from GitHub, and only when it is run without an unpacked release.
Like the other versions, the program otherwise contacts nothing: no account, no server, nothing about you or your earbuds leaves the computer.

## Checking a problem

If PairFree cannot see the earbuds, check that Bluetooth is on and that they are listed in the system's Bluetooth settings — PairFree only uses paired
devices. For the Bluetooth path itself there is a command-line check that needs no window or app:

```
./desktop/linux/build/bin/linuxX64/debugExecutable/pairfree-linux-diag.kexe
```

(built by `:linux:linkDebugExecutableLinuxX64`). It prints what BlueZ knows, and its `channel`, `connect` and `gatt` commands retry one service by hand —
`pairfree-linux-diag gatt AA:BB:CC:DD:EE:FF`, for instance, opens a JBL command service and prints what the earbuds notify.

## For developers

The Linux side lives in `desktop/linux`: `LinuxTransport` (the adapter and the paired devices), `LinuxSdp` and `LinuxRfcommLink` (the serial channel),
`LinuxGatt` (Bluetooth LE over BlueZ's `AcquireNotify` and `WriteValue`), `LinuxTray` (the StatusNotifier tray) and `AppWindow.kt` (the GTK window).
Everything a brand does is the shared code in `desktop/ui`, `desktop/shell` and `desktop/core`; a new transport detail is the only Linux-specific work.
`docs/DESKTOP.md` is the desktop plan the build follows.
