"""Packs PairFree for Linux as an AppImage, next to the tarball that tools/package_linux.py makes.

    python tools/package_appimage.py PairFree.kexe 0.30.0 OUT_DIR [--arch aarch64]

The AppImage bundles GTK 4, BlueZ, Cairo and the other libraries the program links to, plus GTK's schemas and the Adwaita icons, so a
distribution does not need the development packages or a system GTK 4. It also carries the copyright files of the bundled Debian packages
and writes a CycloneDX SBOM next to the AppImage. Build it on the oldest distribution the release supports (CI uses Ubuntu 22.04): the
program and the bundled libraries must not need a newer glibc than the oldest system the AppImage is meant to run on.

linuxdeploy and appimagetool are downloaded on first use, with the versions and SHA-256 in this file. Pass --linuxdeploy or --appimagetool
to use copies already on the machine. The AppImage carries update information for Gear Lever and AppImageUpdate; appimagetool writes the
.zsync file, which is required: the release cannot be updated without it.
"""
import argparse
import datetime
import hashlib
import json
import os
import pathlib
import platform
import re
import shutil
import subprocess
import sys
import urllib.parse
import urllib.request
import uuid

import package_linux

DEFAULT_REPOSITORY = "Omega-Destroyer/PairFree"
APPDIR_PLACEHOLDER = "/__PAIRFREE_APPDIR__"
ARCHES = {"x86_64": "x86_64", "amd64": "x86_64", "aarch64": "aarch64", "arm64": "aarch64"}

# Pinned so a release build uses the same tools twice. linuxdeploy has no versioned release after 1-alpha-20251107-1; use that, not continuous.
TOOLS = {
    ("linuxdeploy", "x86_64"): (
        "1-alpha-20251107-1",
        "https://github.com/linuxdeploy/linuxdeploy/releases/download/1-alpha-20251107-1/linuxdeploy-x86_64.AppImage",
        "c20cd71e3a4e3b80c3483cef793cda3f4e990aca14014d23c544ca3ce1270b4d",
    ),
    ("linuxdeploy", "aarch64"): (
        "1-alpha-20251107-1",
        "https://github.com/linuxdeploy/linuxdeploy/releases/download/1-alpha-20251107-1/linuxdeploy-aarch64.AppImage",
        "620095110d693282b8ebeb244a95b5e911cf8f65f76c88b4b47d16ae6346fcff",
    ),
    ("appimagetool", "x86_64"): (
        "1.9.1",
        "https://github.com/AppImage/appimagetool/releases/download/1.9.1/appimagetool-x86_64.AppImage",
        "ed4ce84f0d9caff66f50bcca6ff6f35aae54ce8135408b3fa33abfc3cb384eb0",
    ),
    ("appimagetool", "aarch64"): (
        "1.9.1",
        "https://github.com/AppImage/appimagetool/releases/download/1.9.1/appimagetool-aarch64.AppImage",
        "f0837e7448a0c1e4e650a93bb3e85802546e60654ef287576f46c71c126a9158",
    ),
}

APPRUN = """#!/bin/sh
HERE="$(dirname "$(readlink -f "$0")")"
export LD_LIBRARY_PATH="$HERE/usr/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"
export GSETTINGS_SCHEMA_DIR="$HERE/usr/share/glib-2.0/schemas"
GDK_PIXBUF_CACHE="$(ls "$HERE"/usr/lib/gdk-pixbuf-2.0/*/loaders.cache 2>/dev/null | head -n 1)"
if [ -n "$GDK_PIXBUF_CACHE" ] && [ -f "$GDK_PIXBUF_CACHE" ]; then
    GDK_PIXBUF_CACHE_USER="${XDG_CACHE_HOME:-$HOME/.cache}/pairfree/gdk-pixbuf-loaders.cache"
    mkdir -p "$(dirname "$GDK_PIXBUF_CACHE_USER")"
    sed "s|/__PAIRFREE_APPDIR__|$HERE|g" "$GDK_PIXBUF_CACHE" > "$GDK_PIXBUF_CACHE_USER"
    export GDK_PIXBUF_MODULE_FILE="$GDK_PIXBUF_CACHE_USER"
fi
export XDG_DATA_DIRS="$HERE/usr/share:${XDG_DATA_DIRS:-/usr/local/share:/usr/share}"
exec "$HERE/usr/bin/PairFree" "$@"
"""


def cache_dir() -> pathlib.Path:
    base = pathlib.Path(os.environ.get("XDG_CACHE_HOME", pathlib.Path.home() / ".cache"))
    return base / "pairfree" / "appimage"


def sha256(path: pathlib.Path) -> str:
    digest = hashlib.sha256()
    with open(path, "rb") as f:
        for block in iter(lambda: f.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def normalize_arch(arch: str | None = None) -> str:
    arch = (arch or platform.machine()).lower()
    try:
        return ARCHES[arch]
    except KeyError as error:
        raise SystemExit(f"unsupported architecture {arch!r}: use x86_64 or aarch64") from error


def download(name: str, folder: pathlib.Path, arch: str) -> pathlib.Path:
    """Downloads one pinned tool and checks its SHA-256 before it is ever executed."""
    version, url, expected = TOOLS[(name, arch)]
    target = folder / f"{name}-{version}-{arch}.AppImage"
    if target.exists() and sha256(target) == expected:
        return target
    folder.mkdir(parents=True, exist_ok=True)
    print(f"downloading {name} {version} ({arch})")
    with urllib.request.urlopen(url) as response, open(target, "wb") as f:
        shutil.copyfileobj(response, f)
    actual = sha256(target)
    if actual != expected:
        target.unlink()
        raise SystemExit(f"{name}: SHA-256 is {actual}, expected {expected}")
    target.chmod(0o755)
    return target


def tool(name: str, explicit: pathlib.Path | None, folder: pathlib.Path, arch: str) -> pathlib.Path:
    if explicit is not None:
        if not explicit.is_file():
            raise SystemExit(f"{name} not found: {explicit}")
        if not os.access(explicit, os.X_OK):
            explicit.chmod(explicit.stat().st_mode | 0o111)
        return explicit
    return download(name, folder, arch)


def run(command: list[pathlib.Path | str], cwd: pathlib.Path | None = None) -> None:
    env = dict(os.environ)
    env.setdefault("APPIMAGE_EXTRACT_AND_RUN", "1")
    subprocess.run([str(part) for part in command], check=True, env=env, cwd=cwd)


def prepare(program: pathlib.Path, appdir: pathlib.Path) -> None:
    """Writes the files linuxdeploy needs; no system library is read yet."""
    if appdir.exists():
        shutil.rmtree(appdir)
    (appdir / "usr" / "bin").mkdir(parents=True)
    shutil.copy2(program, appdir / "usr" / "bin" / "PairFree")
    (appdir / "pairfree.desktop").write_text(package_linux.DESKTOP, encoding="utf-8", newline="\n")
    (appdir / "pairfree.png").write_bytes(package_linux.icon_png())


def write_apprun(appdir: pathlib.Path) -> None:
    apprun = appdir / "AppRun"
    if apprun.exists() or apprun.is_symlink():
        apprun.unlink()
    apprun.write_text(APPRUN, encoding="utf-8", newline="\n")
    apprun.chmod(0o755)


def deploy(program: pathlib.Path, appdir: pathlib.Path, linuxdeploy: pathlib.Path) -> None:
    """Copies the program's libraries with linuxdeploy, then replaces its AppRun symlink with our environment."""
    prepare(program, appdir)
    run([
        linuxdeploy,
        "--appdir", appdir,
        "--executable", appdir / "usr" / "bin" / "PairFree",
        "--desktop-file", appdir / "pairfree.desktop",
        "--icon-file", appdir / "pairfree.png",
        "--icon-filename", "pairfree",
    ])
    write_apprun(appdir)


def copy_gtk_data(appdir: pathlib.Path) -> None:
    """GTK needs its compiled schemas and at least one icon theme; the AppImage does not use the host's."""
    schemas = pathlib.Path("/usr/share/glib-2.0/schemas/gschemas.compiled")
    if not schemas.is_file():
        raise SystemExit(f"{schemas} is missing: install GTK 4's schemas before packaging")
    target = appdir / "usr" / "share" / "glib-2.0" / "schemas"
    target.mkdir(parents=True, exist_ok=True)
    shutil.copy2(schemas, target / schemas.name)

    source = pathlib.Path("/usr/share/icons/Adwaita")
    if not source.is_dir():
        raise SystemExit(f"{source} is missing: install adwaita-icon-theme before packaging")
    target = appdir / "usr" / "share" / "icons" / "Adwaita"
    target.mkdir(parents=True, exist_ok=True)
    shutil.copy2(source / "index.theme", target / "index.theme")
    sizes = [child for child in source.iterdir() if child.is_dir() and re.fullmatch(r"\d+x\d+", child.name)]
    if not sizes:
        raise SystemExit(f"{source} has no PNG icon sizes to bundle")
    for child in sizes:
        shutil.copytree(child, target / child.name)

    copy_gdk_pixbuf_loaders(appdir)


def copy_gdk_pixbuf_loaders(appdir: pathlib.Path) -> None:
    """GdkPixbuf loads PNG and SVG through modules, which must travel with the AppImage and be listed in its own cache."""
    try:
        module_dir = subprocess.check_output(
            ["pkg-config", "--variable=gdk_pixbuf_moduledir", "gdk-pixbuf-2.0"], text=True).strip()
    except (OSError, subprocess.CalledProcessError) as error:
        raise SystemExit("pkg-config cannot find gdk-pixbuf-2.0") from error
    source = pathlib.Path(module_dir)
    if not source.is_dir():
        raise SystemExit(f"{source} is missing: install libgdk-pixbuf-2.0-dev before packaging")
    target = appdir / "usr" / "lib" / "gdk-pixbuf-2.0" / source.parent.name / "loaders"
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copytree(source, target)

    query = source.parent / "gdk-pixbuf-query-loaders"
    if not query.is_file():
        query = source.parent.parent / "gdk-pixbuf-query-loaders"
    if not query.is_file():
        found = shutil.which("gdk-pixbuf-query-loaders")
        if not found:
            raise SystemExit(f"{query} is missing: install libgdk-pixbuf2.0-bin before packaging")
        query = pathlib.Path(found)
    env = dict(os.environ, GDK_PIXBUF_MODULEDIR=f"{APPDIR_PLACEHOLDER}/{target.relative_to(appdir).as_posix()}")
    cache = subprocess.run([query], check=True, env=env, capture_output=True, text=True).stdout
    (target.parent / "loaders.cache").write_text(cache, encoding="utf-8", newline="\n")


def is_elf(path: pathlib.Path) -> bool:
    try:
        with open(path, "rb") as f:
            return f.read(4) == b"\x7fELF"
    except OSError:
        return False


def bundled_elf_files(appdir: pathlib.Path):
    for path in sorted(appdir.rglob("*")):
        if path.is_file() and is_elf(path):
            yield path


def host_library(name: str) -> pathlib.Path | None:
    """The host copy of a bundled soname, from ldconfig's cache: linuxdeploy copies files, so dpkg no longer owns their AppDir paths."""
    try:
        cache = subprocess.check_output(["ldconfig", "-p"], text=True, errors="replace")
    except (OSError, subprocess.CalledProcessError):
        return None
    for line in cache.splitlines():
        if " => " not in line:
            continue
        soname, _, path = line.partition(" => ")
        if soname.split(" (", 1)[0].strip() == name and pathlib.Path(path.strip()).is_file():
            return pathlib.Path(path.strip())
    return None


def package_of(path: pathlib.Path) -> str | None:
    """The Debian package that owns [path] or the host library it was copied from."""
    candidates = [path.resolve()]
    host = host_library(path.name)
    if host is not None:
        candidates.append(host.resolve())
        candidates.append(pathlib.Path("/usr" + str(host)))
    for candidate in candidates:
        try:
            found = subprocess.run(["dpkg", "-S", str(candidate)], check=False, capture_output=True, text=True)
        except OSError:
            return None
        for line in found.stdout.splitlines():
            if ": " in line:
                package = line.split(": ", 1)[0]
                return package.split(":", 1)[0]
    return None


def package_version(package: str) -> tuple[str, str]:
    try:
        text = subprocess.check_output(
            ["dpkg-query", "-W", "-f=${Version}\t${Architecture}", package], text=True).strip()
    except (OSError, subprocess.CalledProcessError) as error:
        raise SystemExit(f"cannot read the version of {package}: install dpkg before packaging") from error
    version, _, architecture = text.partition("\t")
    return version, architecture


def copyright_license(text: str) -> str:
    """The short license name Debian's copyright file gives, when it gives one."""
    names = []
    for line in text.splitlines():
        if line.strip().startswith("License:"):
            name = line.split(":", 1)[1].strip()
            if name and name not in names:
                names.append(name)
    return ", ".join(names) if names else "see the copyright file"


def copy_licenses(appdir: pathlib.Path) -> list[dict[str, str]]:
    """Copies the copyright file of every bundled Debian package and writes THIRD-PARTY.md."""
    licenses = appdir / "usr" / "share" / "licenses" / "pairfree"
    licenses.mkdir(parents=True, exist_ok=True)
    shutil.copy2(package_linux.ROOT / "LICENSE", licenses / "PairFree-LICENSE")
    components: dict[str, dict[str, str]] = {}
    for path in bundled_elf_files(appdir):
        package = package_of(path)
        if package is None or package in components:
            continue
        version, architecture = package_version(package)
        source = pathlib.Path("/usr/share/doc") / package / "copyright"
        if not source.is_file():
            continue
        target = licenses / f"{package}.copyright"
        shutil.copy2(source, target)
        text = source.read_text(encoding="utf-8", errors="replace")
        components[package] = {
            "name": package,
            "version": version,
            "architecture": architecture,
            "license": copyright_license(text),
            "copyright": target.name,
        }
    if not components:
        raise SystemExit("no bundled Debian package was found: run the packaging on Debian or Ubuntu")
    rows = ["# Third-party software in the PairFree AppImage", "",
            "PairFree itself is GPL-3.0; its license is in `PairFree-LICENSE`. The copyright files of the bundled packages are in this folder.",
            "", "| Component | Version | License | Copyright file |", "|---|---|---|---|"]
    for component in sorted(components.values(), key=lambda item: item["name"]):
        rows.append(f"| {component['name']} | {component['version']} | {component['license']} | {component['copyright']} |")
    (licenses / "THIRD-PARTY.md").write_text("\n".join(rows) + "\n", encoding="utf-8", newline="\n")
    return sorted(components.values(), key=lambda item: item["name"])


def write_sbom(out: pathlib.Path, version: str, arch: str, components: list[dict[str, str]]) -> pathlib.Path:
    """Writes a CycloneDX SBOM next to the AppImage, with one component per bundled Debian package."""
    now = datetime.datetime.now(datetime.timezone.utc).isoformat().replace("+00:00", "Z")
    bom = {
        "bomFormat": "CycloneDX",
        "specVersion": "1.5",
        "serialNumber": f"urn:uuid:{uuid.uuid5(uuid.NAMESPACE_URL, f'pairfree:{version}:{arch}')}",
        "version": 1,
        "metadata": {
            "timestamp": now,
            "component": {"type": "application", "name": "PairFree", "version": version},
        },
        "components": [
            {
                "type": "library",
                "name": component["name"],
                "version": component["version"],
                "purl": f"pkg:deb/ubuntu/{urllib.parse.quote(component['name'])}@{urllib.parse.quote(component['version'])}?arch={arch}",
                "licenses": [{"license": {"name": component["license"]}}],
            }
            for component in components
        ],
    }
    target = out / f"PairFree-{version}-linux-{arch}.cdx.json"
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(json.dumps(bom, indent=2) + "\n", encoding="utf-8", newline="\n")
    return target


def update_information(repository: str | None = None, arch: str = "x86_64") -> str:
    """Builds the zsync URL for this repository, so a fork's AppImage does not update from upstream."""
    repository = repository or os.environ.get("GITHUB_REPOSITORY") or DEFAULT_REPOSITORY
    try:
        owner, name = repository.split("/", 1)
    except ValueError as error:
        raise SystemExit(f"repository must be owner/name, not {repository!r}") from error
    if not owner or not name or "/" in name:
        raise SystemExit(f"repository must be owner/name, not {repository!r}")
    return f"gh-releases-zsync|{owner}|{name}|latest|PairFree-*-linux-{arch}.AppImage.zsync"


def package(program: pathlib.Path, version: str, out: pathlib.Path, linuxdeploy: pathlib.Path, appimagetool: pathlib.Path,
            repository: str | None = None, arch: str = "x86_64") -> pathlib.Path:
    if not program.is_file():
        raise SystemExit(f"program not found: {program}")
    out.mkdir(parents=True, exist_ok=True)
    target = out / f"PairFree-{version}-linux-{arch}.AppImage"
    appdir = out / f"PairFree-{version}-{arch}.AppDir"
    deploy(program, appdir, linuxdeploy)
    copy_gtk_data(appdir)
    components = copy_licenses(appdir)
    if target.exists():
        target.unlink()
    zsync = target.with_name(target.name + ".zsync")
    if zsync.exists():
        zsync.unlink()
    run([appimagetool, "--no-appstream", "-u", update_information(repository, arch),
         appdir.resolve(), target.resolve()], cwd=out)
    write_sbom(out, version, arch, components)
    shutil.copy2(appdir / "usr" / "share" / "licenses" / "pairfree" / "THIRD-PARTY.md",
                 out / f"PairFree-{version}-linux-{arch}.THIRD-PARTY.md")
    return target


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("program", type=pathlib.Path)
    parser.add_argument("version")
    parser.add_argument("out", type=pathlib.Path)
    parser.add_argument("--linuxdeploy", type=pathlib.Path)
    parser.add_argument("--appimagetool", type=pathlib.Path)
    parser.add_argument("--repo", help="owner/name whose releases the update information points at; defaults to GITHUB_REPOSITORY")
    parser.add_argument("--arch", help="x86_64 or aarch64; defaults to the host architecture")
    parser.add_argument("--tools", type=pathlib.Path, default=cache_dir(), help="where downloaded tools are kept")
    args = parser.parse_args(argv)
    arch = normalize_arch(args.arch)
    linuxdeploy = tool("linuxdeploy", args.linuxdeploy, args.tools, arch)
    appimagetool = tool("appimagetool", args.appimagetool, args.tools, arch)
    target = package(args.program, args.version, args.out, linuxdeploy, appimagetool, args.repo, arch)
    print(target)
    zsync = target.with_name(target.name + ".zsync")
    if zsync.exists():
        print(zsync)
    return 0


if __name__ == "__main__":
    sys.exit(main())
