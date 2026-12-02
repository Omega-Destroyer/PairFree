"""The Linux release file holds what its readme says, and is the same bytes every time."""
import hashlib
import pathlib
import shutil
import subprocess
import tarfile
import tempfile
import unittest

import package_linux

INSTALLER = pathlib.Path(package_linux.__file__).with_name("install_linux.sh")


class LinuxPackage(unittest.TestCase):
    def build(self, directory: str) -> pathlib.Path:
        program = pathlib.Path(directory) / "PairFree.kexe"
        program.write_bytes(b"\x7fELF test program")
        return package_linux.package(program, "9.8.7", pathlib.Path(directory) / "out")

    def test_contents(self):
        with tempfile.TemporaryDirectory() as d:
            path = self.build(d)
            self.assertEqual("PairFree-9.8.7-linux-x86_64.tar.gz", path.name)
            with tarfile.open(path) as tar:
                names = {m.name: m for m in tar.getmembers()}
                root = "PairFree-9.8.7/"
                self.assertEqual({"PairFree", "pairfree.desktop", "pairfree.png", "install.sh", "README.txt", "LICENSE"}, {n.removeprefix(root) for n in names})
                self.assertEqual(0o755, names[root + "PairFree"].mode)
                self.assertEqual(0o755, names[root + "install.sh"].mode)
                self.assertEqual(b"\x7fELF test program", tar.extractfile(root + "PairFree").read())
                self.assertTrue(tar.extractfile(root + "pairfree.png").read().startswith(b"\x89PNG"))
                self.assertIn("PairFree 9.8.7 for Linux", tar.extractfile(root + "README.txt").read().decode())
                self.assertIn("Exec=PairFree", tar.extractfile(root + "pairfree.desktop").read().decode())
                self.assertEqual(INSTALLER.read_bytes(), tar.extractfile(root + "install.sh").read())

    def test_same_bytes_every_time(self):
        with tempfile.TemporaryDirectory() as a, tempfile.TemporaryDirectory() as b:
            digests = [hashlib.sha256(self.build(d).read_bytes()).hexdigest() for d in (a, b)]
            self.assertEqual(digests[0], digests[1])

    def test_installer_is_valid_sh(self):
        syntax = subprocess.run(["sh", "-n", str(INSTALLER)], capture_output=True, text=True)
        self.assertEqual(0, syntax.returncode, syntax.stderr)
        self.assertTrue(INSTALLER.read_text(encoding="utf-8").startswith("#!/bin/sh\n"))

    def test_installer_help(self):
        done = subprocess.run(["sh", str(INSTALLER), "--help"], capture_output=True, text=True)
        self.assertEqual(0, done.returncode, done.stderr)
        self.assertIn("--uninstall", done.stdout)
        self.assertIn("--check", done.stdout)

    def test_installer_maps_libraries(self):
        if not any(shutil.which(pm) for pm in ("apt-get", "dnf", "pacman")):
            self.skipTest("no known package manager")
        done = subprocess.run(["sh", str(INSTALLER), "--print-packages", "libgtk-4.so.1"], capture_output=True, text=True)
        self.assertEqual(0, done.returncode, done.stderr)
        self.assertIn(done.stdout.strip(), {"libgtk-4-1", "gtk4"})
        unknown = subprocess.run(["sh", str(INSTALLER), "--print-packages", "libnot-a-real.so.9"], capture_output=True, text=True)
        self.assertEqual(0, unknown.returncode, unknown.stderr)
        self.assertEqual("", unknown.stdout.strip())

    def test_installer_is_piped_from_the_upstream_repository(self):
        text = INSTALLER.read_text(encoding="utf-8")
        # The one-liner must name the upstream repository, never a fork, and so must the release it fetches.
        one_liner = "curl -fsSL https://raw.githubusercontent.com/Omega-Destroyer/PairFree/main/tools/install_linux.sh | sh"
        self.assertIn(one_liner, text)
        self.assertIn("API_URL=https://api.github.com/repos/$UPSTREAM/releases/latest", text)
        self.assertIn("UPSTREAM=Omega-Destroyer/PairFree", text)
        self.assertIn(one_liner, pathlib.Path(INSTALLER.parent.parent / "README.md").read_text(encoding="utf-8"))
        # Piped, the script answers the options that need nothing from the release without fetching it.
        piped = subprocess.run(["sh", "-s", "--", "--help"], input=text, capture_output=True, text=True)
        self.assertEqual(0, piped.returncode, piped.stderr)
        self.assertIn("--uninstall", piped.stdout)


if __name__ == "__main__":
    unittest.main()
