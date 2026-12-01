"""The Linux release file holds what its readme says, and is the same bytes every time."""
import hashlib
import pathlib
import tarfile
import tempfile
import unittest

import package_linux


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

    def test_same_bytes_every_time(self):
        with tempfile.TemporaryDirectory() as a, tempfile.TemporaryDirectory() as b:
            digests = [hashlib.sha256(self.build(d).read_bytes()).hexdigest() for d in (a, b)]
            self.assertEqual(digests[0], digests[1])


if __name__ == "__main__":
    unittest.main()
