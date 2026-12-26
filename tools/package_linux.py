"""Packs PairFree for Linux's release file: the program, its icon, a menu entry, an installer and a short readme (docs/LINUX.md).

    python tools/package_linux.py PairFree.kexe 0.23.0 OUT_DIR

writes OUT_DIR/PairFree-0.23.0-linux-x86_64.tar.gz. Upload it with its signature, which the owner makes with the release key
(`python tools/release_signing.py sign PairFree-0.23.0-linux-x86_64.tar.gz --private KEY`, writing the same name plus `.sig`): the installer
refuses a release without it. The program is the release build of `:app:linkReleaseExecutableLinuxX64`. Needs Pillow for
the icon, which is drawn from PairFree.ico (tools/gen_app_icon.py).
"""
import io
import pathlib
import re
import sys
import tarfile

from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parent.parent
ICON = ROOT / "desktop" / "app" / "PairFree.ico"

DESKTOP = """[Desktop Entry]
Type=Application
Name=PairFree
Comment=Settings for earbuds and headphones of many brands
Exec=PairFree
Icon=pairfree
Terminal=false
Categories=AudioVideo;Audio;Settings;
Keywords=earbuds;headphones;bluetooth;equalizer;noise cancelling;
"""

# The installer that ships in the file, kept as its own script so it can be read and run on its own.
INSTALL = pathlib.Path(__file__).with_name("install_linux.sh").read_text(encoding="utf-8")

README = """PairFree {version} for Linux
============================

Controls the settings of earbuds and headphones of many brands: noise control, the equalizer, touch controls and more.
No account, and nothing leaves your computer.

Run it:        ./PairFree
Or install it: ./install.sh   (checks the libraries it needs, then copies PairFree to ~/.local with a menu entry; no root needed,
               except that missing libraries are installed through sudo, after asking, with apt-get, dnf, zypper or pacman)

The installer is also a one-liner that fetches this release itself, from the upstream repository, and installs it only when the release's
signature (PairFree-{version}-linux-x86_64.tar.gz.sig) verifies against PairFree's release key:
curl -fsSL https://raw.githubusercontent.com/Omega-Destroyer/PairFree/v{version}/tools/install_linux.sh | sh

It needs a desktop with GTK 4 and BlueZ (Bluetooth) running. Pair your earbuds in the system's Bluetooth settings first; PairFree works with the
devices the system already knows. For the hearing and fit tests' tones it also uses paplay, pw-play or aplay, and pactl to set the volume;
zenity or kdialog import and export equalizer profiles. Stock GNOME shows no tray icon without an extension (AppIndicator and
KStatusNotifierItem Support): without a tray, closing the window ends PairFree.

What it covers and leaves out, and how to report a problem: https://github.com/Omega-Destroyer/PairFree/blob/main/docs/LINUX.md
PairFree is free software under the GPL-3.0 (LICENSE).
"""


def icon_png() -> bytes:
    with Image.open(ICON) as image:
        image.size  # the largest frame
        buffer = io.BytesIO()
        image.convert("RGBA").resize((256, 256)).save(buffer, "PNG")
        return buffer.getvalue()


def add(tar: tarfile.TarFile, name: str, data: bytes, mode: int) -> None:
    info = tarfile.TarInfo(f"PairFree-{VERSION}/{name}")
    info.size = len(data)
    info.mode = mode
    info.mtime = 0  # the same bytes every time
    info.uid = info.gid = 0
    info.uname = info.gname = "root"
    tar.addfile(info, io.BytesIO(data))


def package(program: pathlib.Path, version: str, out: pathlib.Path) -> pathlib.Path:
    global VERSION
    VERSION = version
    target = out / f"PairFree-{version}-linux-x86_64.tar.gz"
    out.mkdir(parents=True, exist_ok=True)
    with open(target, "wb") as raw:
        # gzip's own timestamp too, for the same bytes every time
        import gzip
        with gzip.GzipFile(filename="", mode="wb", fileobj=raw, mtime=0) as gz, tarfile.open(fileobj=gz, mode="w", format=tarfile.GNU_FORMAT) as tar:
            add(tar, "PairFree", program.read_bytes(), 0o755)
            add(tar, "pairfree.desktop", DESKTOP.encode(), 0o644)
            add(tar, "pairfree.png", icon_png(), 0o644)
            add(tar, "install.sh", INSTALL.encode(), 0o755)
            add(tar, "README.txt", README.format(version=version).encode(), 0o644)
            add(tar, "LICENSE", (ROOT / "LICENSE").read_bytes(), 0o644)
    return target


VERSION = ""

def check_installer_version(version: str) -> None:
    """The installer downloads the release it was written for: its RELEASE_VERSION must be the one being packed."""
    found = re.search(r"^RELEASE_VERSION=(\S+)$", INSTALL, re.M)
    if not found or found.group(1) != version:
        raise SystemExit(f"tools/install_linux.sh has RELEASE_VERSION={found and found.group(1)}, not {version}: bump it (and the tag in the README and docs/LINUX.md) first")


if __name__ == "__main__":
    if len(sys.argv) != 4:
        raise SystemExit(__doc__)
    check_installer_version(sys.argv[2])
    print(package(pathlib.Path(sys.argv[1]), sys.argv[2], pathlib.Path(sys.argv[3])))
