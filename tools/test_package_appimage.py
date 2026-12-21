"""The AppImage packager writes the files AppImage expects, and calls the tools with the paths that make them work.

The tests that need GTK's schemas or the Adwaita icons skip themselves on a machine that does not have them; the CI job builds a real
AppImage on Ubuntu 22.04, which is where the bundled libraries come from.
"""
import os
import pathlib
import shutil
import stat
import subprocess
import tempfile
import unittest

import package_appimage

SH = shutil.which("sh")
HAS_GTK_DATA = (pathlib.Path("/usr/share/glib-2.0/schemas/gschemas.compiled").is_file()
                and pathlib.Path("/usr/share/icons/Adwaita").is_dir()
                and shutil.which("pkg-config") is not None
                and subprocess.run(["pkg-config", "--exists", "gdk-pixbuf-2.0"], check=False).returncode == 0)


def executable(path: pathlib.Path, body: str) -> pathlib.Path:
    path.write_text("#!/bin/sh\n" + body, encoding="utf-8", newline="\n")
    path.chmod(path.stat().st_mode | stat.S_IXUSR)
    return path


class Prepare(unittest.TestCase):
    def test_program_desktop_and_icon(self):
        with tempfile.TemporaryDirectory() as d:
            root = pathlib.Path(d)
            program = root / "PairFree.kexe"
            program.write_bytes(b"\x7fELF test program")
            appdir = root / "AppDir"
            package_appimage.prepare(program, appdir)
            self.assertEqual(b"\x7fELF test program", (appdir / "usr" / "bin" / "PairFree").read_bytes())
            self.assertTrue((appdir / "pairfree.png").read_bytes().startswith(b"\x89PNG"))
            self.assertIn("Exec=PairFree", (appdir / "pairfree.desktop").read_text(encoding="utf-8"))

    def test_prepare_replaces_an_old_appdir(self):
        with tempfile.TemporaryDirectory() as d:
            root = pathlib.Path(d)
            program = root / "PairFree.kexe"
            program.write_bytes(b"\x7fELF test program")
            appdir = root / "AppDir"
            (appdir / "stale").mkdir(parents=True)
            package_appimage.prepare(program, appdir)
            self.assertFalse((appdir / "stale").exists())


@unittest.skipUnless(SH, "no sh")
class AppRun(unittest.TestCase):
    @unittest.skipIf(os.name == "nt", "needs POSIX file modes")
    def test_apprun_sets_the_bundle_and_starts_the_program(self):
        with tempfile.TemporaryDirectory() as d:
            appdir = pathlib.Path(d) / "AppDir"
            appdir.mkdir()
            package_appimage.write_apprun(appdir)
            apprun = appdir / "AppRun"
            text = apprun.read_text(encoding="utf-8")
            self.assertIn('HERE="$(dirname "$(readlink -f "$0")")"', text)
            self.assertIn("GSETTINGS_SCHEMA_DIR", text)
            self.assertIn("GDK_PIXBUF_MODULE_FILE", text)
            self.assertIn('exec "$HERE/usr/bin/PairFree" "$@"', text)
            self.assertTrue(apprun.stat().st_mode & stat.S_IXUSR)
            self.assertEqual(0, subprocess.run([SH, "-n", str(apprun)], capture_output=True).returncode)


@unittest.skipUnless(SH, "no sh")
class Deploy(unittest.TestCase):
    @unittest.skipIf(os.name == "nt", "runs a shell script as a fake linuxdeploy")
    def test_linuxdeploy_gets_the_appdir_program_desktop_and_icon(self):
        with tempfile.TemporaryDirectory() as d:
            root = pathlib.Path(d)
            program = root / "PairFree.kexe"
            program.write_bytes(b"\x7fELF test program")
            fake = executable(root / "linuxdeploy", 'printf "%s\\n" "$@" > "$(dirname "$0")/args"\n')
            appdir = root / "AppDir"
            package_appimage.deploy(program, appdir, fake)
            args = (root / "args").read_text(encoding="utf-8").splitlines()
            self.assertEqual(str(appdir), args[args.index("--appdir") + 1])
            self.assertIn(str(appdir / "usr" / "bin" / "PairFree"), args)
            self.assertIn("pairfree", args)
            self.assertFalse((appdir / "AppRun").is_symlink())
            self.assertTrue((appdir / "AppRun").read_text(encoding="utf-8").startswith("#!/bin/sh\n"))


@unittest.skipUnless(HAS_GTK_DATA, "GTK schemas and Adwaita icons are not installed")
class GtkData(unittest.TestCase):
    def test_schemas_and_png_icons_are_copied(self):
        with tempfile.TemporaryDirectory() as d:
            appdir = pathlib.Path(d) / "AppDir"
            package_appimage.copy_gtk_data(appdir)
            self.assertTrue((appdir / "usr" / "share" / "glib-2.0" / "schemas" / "gschemas.compiled").is_file())
            self.assertTrue((appdir / "usr" / "share" / "icons" / "Adwaita" / "index.theme").is_file())
            self.assertTrue(any((appdir / "usr" / "share" / "icons" / "Adwaita").glob("[0-9]*x[0-9]*/*/*.png")))
            cache = next((appdir / "usr" / "lib" / "gdk-pixbuf-2.0").glob("*/loaders.cache"))
            self.assertTrue(cache.is_file())
            self.assertIn(package_appimage.APPDIR_PLACEHOLDER, cache.read_text(encoding="utf-8"))


class UpdateInformation(unittest.TestCase):
    def test_points_at_the_release_asset_that_appimagetool_writes(self):
        self.assertEqual("gh-releases-zsync|Omega-Destroyer|PairFree|latest|PairFree-*-linux-x86_64.AppImage.zsync",
                         package_appimage.update_information("Omega-Destroyer/PairFree"))

    def test_follows_the_repository_that_builds_the_appimage(self):
        self.assertEqual("gh-releases-zsync|YoannDev90|PairFree|latest|PairFree-*-linux-x86_64.AppImage.zsync",
                         package_appimage.update_information("YoannDev90/PairFree"))

    def test_names_the_architecture(self):
        self.assertEqual("gh-releases-zsync|Omega-Destroyer|PairFree|latest|PairFree-*-linux-aarch64.AppImage.zsync",
                         package_appimage.update_information("Omega-Destroyer/PairFree", "aarch64"))

    def test_rejects_a_repository_without_an_owner(self):
        with self.assertRaises(SystemExit):
            package_appimage.update_information("PairFree")


class Architecture(unittest.TestCase):
    def test_accepts_the_names_uname_and_dpkg_use(self):
        self.assertEqual("x86_64", package_appimage.normalize_arch("amd64"))
        self.assertEqual("aarch64", package_appimage.normalize_arch("arm64"))
        self.assertEqual("aarch64", package_appimage.normalize_arch("aarch64"))

    def test_rejects_an_unknown_architecture(self):
        with self.assertRaises(SystemExit):
            package_appimage.normalize_arch("riscv64")


class Sbom(unittest.TestCase):
    def test_lists_each_component_and_its_license(self):
        with tempfile.TemporaryDirectory() as d:
            target = package_appimage.write_sbom(pathlib.Path(d), "0.30.0", "aarch64", [
                {"name": "libgtk-4-1", "version": "4.6.9+ds-0ubuntu0.22.04.2", "architecture": "arm64", "license": "LGPL-2.1+", "copyright": "libgtk-4-1.copyright"},
            ])
            bom = package_appimage.json.loads(target.read_text(encoding="utf-8"))
            self.assertEqual("CycloneDX", bom["bomFormat"])
            self.assertEqual("aarch64", bom["components"][0]["purl"].split("arch=")[1])
            self.assertEqual("LGPL-2.1+", bom["components"][0]["licenses"][0]["license"]["name"])
            self.assertTrue(bom["serialNumber"].startswith("urn:uuid:"))
