"""The Linux release file holds what its readme says, is the same bytes every time, and its installer behaves.

The installer tests run it under `sh` with stubs (ldd, sudo, curl) on the PATH and a throwaway key pair, so they need no Linux distribution, no apt and
no network; openssl is needed for the signature tests (the same one tools/release_signing.py uses). The installer reads PAIRFREE_PM (the package
manager), PAIRFREE_OS_RELEASE (the os-release file) and PAIRFREE_TEST_KEY_X / PAIRFREE_TEST_KEY_Y (a key for the tests' own key pair, never for use).
"""
import hashlib
import os
import pathlib
import re
import shutil
import subprocess
import tarfile
import tempfile
import unittest

import package_linux
import release_signing

INSTALLER = pathlib.Path(package_linux.__file__).with_name("install_linux.sh")
ROOT = INSTALLER.parent.parent
SH = shutil.which("sh")
HAS_OPENSSL = True
try:
    release_signing.find_openssl()
except SystemExit:
    HAS_OPENSSL = False


def posix(path) -> str:
    """A path in the form the sh and the stubs understand (Git Bash on Windows takes C:/x)."""
    return str(path).replace("\\", "/")


LDD_OK = "echo '\tlibc.so.6 => /lib/libc.so.6 (0x1)'\n"


class Sandbox:
    """A temp folder with a stub folder first on the PATH, a HOME, and an unpacked release."""

    def __init__(self, test: unittest.TestCase):
        self.dir = pathlib.Path(tempfile.mkdtemp())
        test.addCleanup(shutil.rmtree, self.dir, True)
        self.stubs = self.dir / "stubs"
        self.stubs.mkdir()
        self.home = self.dir / "home"
        self.home.mkdir()
        self.release = self.dir / "release"
        self.release.mkdir()
        (self.release / "PairFree").write_bytes(b"\x7fELF test program")
        (self.release / "pairfree.png").write_bytes(b"\x89PNG test icon")
        (self.release / "pairfree.desktop").write_text(package_linux.DESKTOP, encoding="utf-8", newline="\n")
        shutil.copy(INSTALLER, self.release / "install.sh")

    def stub(self, name: str, body: str) -> None:
        path = self.stubs / name
        path.write_text("#!/bin/sh\n" + body, encoding="utf-8", newline="\n")
        path.chmod(0o755)

    def env(self, **extra) -> dict:
        env = dict(os.environ)
        env["PATH"] = str(self.stubs) + os.pathsep + env["PATH"]
        env["HOME"] = posix(self.home)
        env.pop("XDG_DATA_HOME", None)
        env.pop("PAIRFREE_PM", None)
        env.update(extra)
        return env

    def run(self, *args, script=None, cwd=None, **extra):
        script = script or self.release / "install.sh"
        return subprocess.run([SH, posix(script), *args], capture_output=True, text=True, env=self.env(**extra), cwd=cwd or self.dir)


@unittest.skipUnless(SH, "no sh")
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
                readme = tar.extractfile(root + "README.txt").read().decode()
                self.assertIn("PairFree 9.8.7 for Linux", readme)
                self.assertNotIn("no installer", readme)
                self.assertIn("sudo", readme)
                self.assertIn("PairFree/v9.8.7/tools/install_linux.sh", readme)
                self.assertIn("Exec=PairFree", tar.extractfile(root + "pairfree.desktop").read().decode())
                self.assertEqual(INSTALLER.read_bytes(), tar.extractfile(root + "install.sh").read())

    def test_same_bytes_every_time(self):
        with tempfile.TemporaryDirectory() as a, tempfile.TemporaryDirectory() as b:
            digests = [hashlib.sha256(self.build(d).read_bytes()).hexdigest() for d in (a, b)]
            self.assertEqual(digests[0], digests[1])

    def test_packing_refuses_an_installer_for_another_release(self):
        package_linux.check_installer_version(re.search(r"^RELEASE_VERSION=(\S+)$", INSTALLER.read_text(encoding="utf-8"), re.M).group(1))
        with self.assertRaises(SystemExit):
            package_linux.check_installer_version("9.8.7")


@unittest.skipUnless(SH, "no sh")
class InstallerText(unittest.TestCase):
    def test_installer_is_valid_sh(self):
        syntax = subprocess.run([SH, "-n", posix(INSTALLER)], capture_output=True, text=True)
        self.assertEqual(0, syntax.returncode, syntax.stderr)
        self.assertTrue(INSTALLER.read_text(encoding="utf-8").startswith("#!/bin/sh\n"))

    def test_installer_runs_only_in_main(self):
        text = INSTALLER.read_text(encoding="utf-8")
        self.assertTrue(text.rstrip().endswith('main "$@"'), "the last line calls main, so a truncated pipe executes nothing")
        self.assertEqual(1, len(re.findall(r'^main "\$@"$', text, re.M)))

    def test_tag_and_key_match_the_repository(self):
        text = INSTALLER.read_text(encoding="utf-8")
        version = re.search(r"^RELEASE_VERSION=(\S+)$", text, re.M).group(1)
        gradle = (ROOT / "android" / "app" / "build.gradle.kts").read_text(encoding="utf-8")
        self.assertEqual(re.search(r'versionName = "([\d.]+)"', gradle).group(1), version, "bump RELEASE_VERSION with versionName")
        one_liner = f"curl -fsSL https://raw.githubusercontent.com/Omega-Destroyer/PairFree/v{version}/tools/install_linux.sh | sh"
        for doc in ("README.md", "docs/LINUX.md"):
            body = (ROOT / doc).read_text(encoding="utf-8")
            self.assertIn(one_liner, body, doc)
            self.assertNotIn("PairFree/main/tools/install_linux.sh", body, doc)
        self.assertIn(one_liner, text)
        self.assertIn("UPSTREAM=Omega-Destroyer/PairFree", text)
        self.assertNotIn("digest", text, "the API's digest field is not relied on")
        keys = (ROOT / "desktop" / "shell" / "src" / "commonMain" / "kotlin" / "UpdateKeyData.kt").read_text(encoding="utf-8")
        for name in ("X", "Y"):
            self.assertEqual(re.search(rf'UPDATE_KEY_{name} = "([0-9a-f]{{64}})"', keys).group(1), re.search(rf"^KEY_{name}=([0-9a-f]{{64}})$", text, re.M).group(1))

    def test_installer_help(self):
        done = subprocess.run([SH, posix(INSTALLER), "--help"], capture_output=True, text=True)
        self.assertEqual(0, done.returncode, done.stderr)
        self.assertIn("--uninstall", done.stdout)
        self.assertIn("--check", done.stdout)
        self.assertIn("sudo", done.stdout)

    def test_help_when_piped(self):
        piped = subprocess.run([SH, "-s", "--", "--help"], input=INSTALLER.read_text(encoding="utf-8"), capture_output=True, text=True)
        self.assertEqual(0, piped.returncode, piped.stderr)
        self.assertIn("--uninstall", piped.stdout)

    def test_os_release_fallback_and_detection(self):
        box = Sandbox(self)
        osr = box.dir / "os-release"
        osr.write_text('ID=arch\nPRETTY_NAME="Test Arch"\n', encoding="utf-8")
        box.stub("ldd", LDD_OK)
        box.stub("uname", "echo x86_64\n")
        done = box.run("--check", PAIRFREE_OS_RELEASE=posix(osr))
        self.assertEqual(0, done.returncode, done.stderr)
        self.assertIn("Test Arch", done.stdout)
        self.assertIn("/usr/lib/os-release", INSTALLER.read_text(encoding="utf-8"))

    def test_opensuse_and_sles_use_zypper_before_other_package_managers(self):
        for os_release in ('ID="opensuse-tumbleweed"\nID_LIKE="opensuse suse"\n', 'ID="opensuse-leap"\nID_LIKE="suse opensuse"\n', 'ID="sles"\nID_LIKE="suse"\n'):
            with self.subTest(os_release):
                box = Sandbox(self)
                osr = box.dir / "os-release"
                osr.write_text(os_release, encoding="utf-8")
                box.stub("ldd", "echo '\tlibgtk-4.so.1 => not found'\n")
                box.stub("uname", "echo x86_64\n")
                for pm in ("apt-get", "dnf", "zypper"):
                    box.stub(pm, "exit 0\n")
                done = box.run("--prefix", posix(box.dir / "prefix"), PAIRFREE_OS_RELEASE=posix(osr), PAIRFREE_ANSWER="n")
                self.assertEqual(0, done.returncode, done.stderr)
                self.assertIn("sudo zypper --non-interactive install libgtk-4-1", done.stdout)


@unittest.skipUnless(SH, "no sh")
class LibraryMapping(unittest.TestCase):
    def packages(self, pm: str, libs: str) -> str:
        done = Sandbox(self).run("--print-packages", libs, PAIRFREE_PM=pm)
        self.assertEqual(0, done.returncode, done.stderr)
        return done.stdout.strip()

    def test_apt_dnf_zypper_pacman(self):
        libs = "libgtk-4.so.1 libbluetooth.so.3 libstdc++.so.6(GLIBCXX_3.4.30) libgcc_s.so.1"
        self.assertEqual("libbluetooth3 libgcc-s1 libgtk-4-1 libstdc++6", self.packages("apt-get", libs))
        self.assertEqual("bluez-libs gtk4 libgcc libstdc++", self.packages("dnf", libs))
        self.assertEqual("libbluetooth3 libgcc_s1 libgtk-4-1 libstdc++6", self.packages("zypper", libs))
        self.assertEqual("libcairo2 libgio-2_0-0 libgstreamer-1_0-0 libgstvideo-1_0-0 libpango-1_0-0 libvulkan1",
                         self.packages("zypper", "libgio-2.0.so.0 libpango-1.0.so.0 libcairo.so.2 libgstreamer-1.0.so.0 libgstvideo-1.0.so.0 libvulkan.so.1"))
        self.assertEqual("bluez-libs gcc-libs gtk4", self.packages("pacman", libs), "Arch's libbluetooth is bluez-libs; both gcc libraries are gcc-libs")

    def test_unknown_library_prints_nothing(self):
        self.assertEqual("", self.packages("apt-get", "libnot-a-real.so.9"))


@unittest.skipUnless(SH, "no sh")
class LibraryCheck(unittest.TestCase):
    def check(self, ldd_body: str, *args, **extra):
        box = Sandbox(self)
        box.stub("ldd", ldd_body)
        box.stub("uname", "echo x86_64\n")
        return box.run("--check", *args, PAIRFREE_PM="apt-get", **extra)

    def test_all_there(self):
        done = self.check(LDD_OK)
        self.assertEqual(0, done.returncode, done.stderr)
        self.assertIn("All the libraries PairFree needs are there.", done.stdout)

    def test_missing_library(self):
        done = self.check("echo '\tlibgtk-4.so.1 => not found'\necho '\tlibbluetooth.so.3 => not found'\n")
        self.assertEqual(1, done.returncode)
        self.assertIn("missing libraries: libbluetooth.so.3 libgtk-4.so.1", done.stderr)
        self.assertNotIn("All the libraries", done.stdout)

    def test_glibc_too_old_is_reported_and_final(self):
        done = self.check("echo \"./PairFree: /lib/libc.so.6: version \\`GLIBC_2.38' not found (required by ./PairFree)\"\nexit 1\n")
        self.assertNotEqual(0, done.returncode)
        self.assertIn("glibc 2.38 or newer", done.stderr)
        self.assertNotIn("All the libraries", done.stdout)

    def test_glibcxx_is_reported_with_the_libstdcxx_package(self):
        body = ("echo \"./PairFree: /usr/lib/libstdc++.so.6: version \\`GLIBCXX_3.4.30' not found (required by ./PairFree)\"\n"
                "echo \"./PairFree: /usr/lib/libstdc++.so.6: version \\`CXXABI_1.3.13' not found (required by ./PairFree)\"\n"
                "echo \"./PairFree: /lib/libgcc_s.so.1: version \\`GCC_12.0.0' not found (required by ./PairFree)\"\n"
                "exit 1\n")
        done = self.check(body)
        self.assertEqual(1, done.returncode)
        for text in ("libstdc++.so.6(GLIBCXX_3.4.30)", "libstdc++.so.6(CXXABI_1.3.13)", "libgcc_s.so.1(GCC_12.0.0)"):
            self.assertIn(text, done.stderr)
        self.assertNotIn("All the libraries", done.stdout)
        mapped = Sandbox(self).run("--print-packages", "libstdc++.so.6(GLIBCXX_3.4.30) libgcc_s.so.1(GCC_12.0.0)", PAIRFREE_PM="apt-get")
        self.assertEqual("libgcc-s1 libstdc++6", mapped.stdout.strip())

    def test_ldd_cannot_list_does_not_die(self):
        done = self.check("echo 'Error loading shared library libc.so.6: no such file' >&2\nexit 1\n")
        self.assertEqual(2, done.returncode, done.stderr)
        self.assertIn("could not be listed", done.stderr)
        self.assertNotIn("All the libraries", done.stdout)

    def test_no_deps_installs_without_ldd(self):
        box = Sandbox(self)
        box.stub("ldd", "echo broken >&2\nexit 1\n")
        done = box.run("--no-deps", "--prefix", posix(box.dir / "prefix"))
        self.assertEqual(0, done.returncode, done.stderr)
        self.assertTrue((box.dir / "prefix" / "bin" / "PairFree").exists())

    def test_check_never_downloads_and_ignores_a_file_called_pairfree_here(self):
        box = Sandbox(self)
        box.stub("curl", 'echo called > "$0.called"\nexit 22\n')
        here = box.dir / "cwd"
        here.mkdir()
        (here / "PairFree").write_bytes(b"not the program")
        done = subprocess.run([SH, "-s", "--", "--check"], input=INSTALLER.read_text(encoding="utf-8"), capture_output=True, text=True, env=box.env(), cwd=here)
        self.assertNotEqual(0, done.returncode)
        self.assertIn("nothing was downloaded", done.stderr)
        self.assertFalse((box.stubs / "curl.called").exists())


@unittest.skipUnless(SH, "no sh")
class InstallAndRemove(unittest.TestCase):
    def test_install_prefix_and_uninstall(self):
        box = Sandbox(self)
        box.stub("ldd", LDD_OK)
        prefix = box.dir / "pre fix"
        done = box.run("--prefix", posix(prefix))
        self.assertEqual(0, done.returncode, done.stderr)
        self.assertEqual(b"\x7fELF test program", (prefix / "bin" / "PairFree").read_bytes())
        self.assertTrue((prefix / "bin" / "pairfree-uninstall").exists())
        self.assertTrue((prefix / "share" / "icons" / "hicolor" / "256x256" / "apps" / "pairfree.png").exists())
        desktop = (prefix / "share" / "applications" / "pairfree.desktop").read_text(encoding="utf-8")
        self.assertIn(f'Exec="{posix(prefix)}/bin/PairFree"', desktop)
        self.assertEqual(1, desktop.count("Exec="))
        self.assertNotIn("Exec=PairFree", desktop)
        self.assertIn("pairfree-uninstall", done.stdout)
        self.assertIn("--prefix", done.stdout, "the hint to remove it names the prefix")
        # The copy beside the program removes it again, knowing the prefix without being told.
        gone = box.run("--uninstall", script=prefix / "bin" / "pairfree-uninstall")
        self.assertEqual(0, gone.returncode, gone.stderr)
        self.assertFalse((prefix / "bin" / "PairFree").exists())
        self.assertFalse((prefix / "share" / "applications" / "pairfree.desktop").exists())

    def install_with_zypper(self, zypper_body: str):
        box = Sandbox(self)
        marker = posix(box.dir / "installed")
        box.stub("ldd", f"if [ -e '{marker}' ]; then\n{LDD_OK}else\necho '\tlibgtk-4.so.1 => not found'\nfi\n")
        box.stub("uname", "echo x86_64\n")
        box.stub("sudo", 'exec "$@"\n')
        box.stub("zypper", '[ "$2" = install ] || exit 0\n' + zypper_body.format(marker=marker))
        done = box.run("--yes", "--prefix", posix(box.dir / "prefix"), PAIRFREE_PM="zypper")
        self.assertEqual(0, done.returncode, done.stderr)
        return done.stderr

    def test_zypper_exit_106_after_an_install_is_not_reported_as_a_failure(self):
        stderr = self.install_with_zypper("touch '{marker}'\nexit 106\n")
        self.assertNotIn("could not be installed", stderr)
        self.assertNotIn("still missing", stderr)

    def test_a_failed_zypper_install_is_reported(self):
        stderr = self.install_with_zypper("exit 104\n")
        self.assertIn("the packages could not be installed", stderr)
        self.assertIn("still missing after the install: libgtk-4.so.1", stderr)

    def test_default_prefix_is_under_home(self):
        box = Sandbox(self)
        box.stub("ldd", LDD_OK)
        done = box.run("--no-deps")
        self.assertEqual(0, done.returncode, done.stderr)
        self.assertTrue((box.home / ".local" / "bin" / "PairFree").exists())
        removed = box.run("--uninstall")
        self.assertEqual(0, removed.returncode, removed.stderr)
        self.assertFalse((box.home / ".local" / "bin" / "PairFree").exists())

    def test_exec_line_escaping(self):
        if os.name == "nt":
            self.skipTest("Windows paths cannot hold a quote")
        box = Sandbox(self)
        prefix = box.dir / 'a$b`c"d%e'
        done = box.run("--no-deps", "--prefix", posix(prefix))
        self.assertEqual(0, done.returncode, done.stderr)
        desktop = (prefix / "share" / "applications" / "pairfree.desktop").read_text(encoding="utf-8")
        self.assertIn('\\$b\\`c\\"d%%e/bin/PairFree"', desktop)

    def test_exec_escape_function(self):
        box = Sandbox(self)
        script = box.dir / "t.sh"
        script.write_text(INSTALLER.read_text(encoding="utf-8").replace('main "$@"', 'exec_escape "$EXEC_IN"'), encoding="utf-8", newline="\n")
        for given, expected in (("/a b/c", "/a b/c"), ("/a$b", "/a\\$b"), ("/a`b", "/a\\`b"), ('/a"b', '/a\\"b'), ("/a%b", "/a%%b"), ("/a\\b", "/a\\\\\\\\b")):
            done = subprocess.run([SH, posix(script)], capture_output=True, text=True, env=box.env(EXEC_IN=given))
            self.assertEqual(expected, done.stdout, given)

    def test_system_rerun_decides_on_writability(self):
        box = Sandbox(self)
        # The stand-in for sudo is the same user, so it first opens the locked folder, as root's rights would.
        box.stub("sudo", 'echo "$@" >> "$SUDO_LOG"\nchmod 755 "$LOCKED_DIR"\n"$@"\n')
        log = box.dir / "sudo.log"
        locked = box.dir / "locked"
        locked.mkdir()
        locked.chmod(0o555)
        try:
            if os.access(locked, os.W_OK) or (hasattr(os, "geteuid") and os.geteuid() == 0):
                self.skipTest("this system does not honour read-only folders (or root)")
            done = box.run("--no-deps", "--prefix", posix(locked / "deeper" / "x"), SUDO_LOG=posix(log), LOCKED_DIR=posix(locked))
            self.assertEqual(0, done.returncode, done.stderr)
            self.assertIn("through sudo", done.stdout)
            self.assertIn("mkdir", log.read_text())
            log.write_text("")
            ok = box.run("--no-deps", "--prefix", posix(box.dir / "mine" / "x"), SUDO_LOG=posix(log))
            self.assertEqual(0, ok.returncode, ok.stderr)
            self.assertEqual("", log.read_text(), "a writable target never calls sudo")
        finally:
            locked.chmod(0o755)


@unittest.skipUnless(SH and HAS_OPENSSL, "no sh or openssl")
class Signature(unittest.TestCase):
    def setUp(self):
        self.box = Sandbox(self)
        self.key = self.box.dir / "test.pem"
        release_signing.openssl("ecparam", "-name", "prime256v1", "-genkey", "-noout", "-out", str(self.key))
        self.x, self.y = release_signing.public_coordinates(self.key)
        self.other = self.box.dir / "other.pem"
        release_signing.openssl("ecparam", "-name", "prime256v1", "-genkey", "-noout", "-out", str(self.other))
        self.file = self.box.dir / "PairFree-9.9.9-linux-x86_64.tar.gz"

    def verify(self):
        return self.box.run("--verify", posix(self.file), PAIRFREE_TEST_KEY_X=self.x, PAIRFREE_TEST_KEY_Y=self.y)

    def sign(self, key=None):
        self.file.with_name(self.file.name + ".sig").write_bytes(release_signing.sign_bytes(key or self.key, self.file.read_bytes()))

    def test_good_signature_is_accepted(self):
        self.file.write_bytes(b"the release")
        self.sign()
        done = self.verify()
        self.assertEqual(0, done.returncode, done.stderr)
        self.assertIn("matches", done.stdout)

    def test_many_signatures_including_short_integers(self):
        # r or s with leading zero bytes or a high first bit exercise the DER encoding the installer builds.
        for i in range(30):
            self.file.write_bytes(b"release %d" % i)
            self.sign()
            self.assertEqual(0, self.verify().returncode, i)

    def test_changed_file_is_refused(self):
        self.file.write_bytes(b"the release")
        self.sign()
        self.file.write_bytes(b"the release, changed")
        done = self.verify()
        self.assertEqual(1, done.returncode)
        self.assertIn("does not match", done.stderr)

    def test_signature_by_another_key_is_refused(self):
        self.file.write_bytes(b"the release")
        self.sign(self.other)
        self.assertEqual(1, self.verify().returncode)

    def test_missing_signature_is_refused(self):
        self.file.write_bytes(b"the release")
        done = self.verify()
        self.assertEqual(1, done.returncode)
        self.assertIn("missing", done.stderr)

    def test_wrong_size_signature_is_refused(self):
        self.file.write_bytes(b"the release")
        self.file.with_name(self.file.name + ".sig").write_bytes(b"\0" * 63)
        self.assertEqual(1, self.verify().returncode)

    def test_the_embedded_key_refuses_a_test_signature(self):
        self.file.write_bytes(b"the release")
        self.sign()
        self.assertEqual(1, self.box.run("--verify", posix(self.file)).returncode)

    def release_stubs(self, signed: str) -> str:
        """A curl that serves a release packed here, by the URL's file name, and logs the URLs it was asked for."""
        serve = self.box.dir / "serve"
        serve.mkdir(exist_ok=True)
        version = re.search(r"^RELEASE_VERSION=(\S+)$", INSTALLER.read_text(encoding="utf-8"), re.M).group(1)
        with tempfile.TemporaryDirectory() as d:
            program = pathlib.Path(d) / "PairFree.kexe"
            program.write_bytes(b"\x7fELF test program")
            tarball = package_linux.package(program, version, pathlib.Path(d) / "out")
            asset = serve / tarball.name
            shutil.copy(tarball, asset)
        sig = asset.with_name(asset.name + ".sig")
        if signed == "good":
            sig.write_bytes(release_signing.sign_bytes(self.key, asset.read_bytes()))
        elif signed == "bad":
            sig.write_bytes(release_signing.sign_bytes(self.other, asset.read_bytes()))
        self.box.stub("curl", f'''url=
out=
while [ $# -gt 0 ]; do
  case $1 in
    -o) out=$2; shift ;;
    -*) ;;
    *) url=$1 ;;
  esac
  shift
done
echo "$url" >> "{posix(self.box.dir)}/urls.log"
file="{posix(serve)}/${{url##*/}}"
[ -f "$file" ] || exit 22
cp "$file" "$out"
''')
        self.box.stub("ldd", LDD_OK)
        self.box.stub("uname", "echo x86_64\n")
        return version

    def piped(self, *args):
        cwd = self.box.dir / "cwd"
        cwd.mkdir(exist_ok=True)
        env = self.box.env(PAIRFREE_TEST_KEY_X=self.x, PAIRFREE_TEST_KEY_Y=self.y)
        return subprocess.run([SH, "-s", "--", "--no-deps", *args], input=INSTALLER.read_text(encoding="utf-8"), capture_output=True, text=True, env=env, cwd=cwd)

    def test_fetch_installs_a_signed_release(self):
        version = self.release_stubs("good")
        done = self.piped("--prefix", posix(self.box.dir / "p"))
        self.assertEqual(0, done.returncode, done.stderr + done.stdout)
        self.assertTrue((self.box.dir / "p" / "bin" / "PairFree").exists())
        self.assertTrue((self.box.dir / "p" / "bin" / "pairfree-uninstall").exists())
        base = f"https://github.com/Omega-Destroyer/PairFree/releases/download/v{version}/PairFree-{version}-linux-x86_64.tar.gz"
        self.assertEqual([base, base + ".sig"], (self.box.dir / "urls.log").read_text().split())

    def test_fetch_refuses_a_release_without_a_signature(self):
        self.release_stubs("none")
        done = self.piped("--prefix", posix(self.box.dir / "p"))
        self.assertNotEqual(0, done.returncode)
        self.assertIn("no signature", done.stderr)
        self.assertFalse((self.box.dir / "p").exists())

    def test_fetch_refuses_a_bad_signature(self):
        self.release_stubs("bad")
        done = self.piped("--prefix", posix(self.box.dir / "p"))
        self.assertNotEqual(0, done.returncode)
        self.assertIn("could not be verified", done.stderr)
        self.assertFalse((self.box.dir / "p").exists())

TOOLS = "sh sed head tr id mktemp sort grep awk uname cat rm mkdir cp tar dirname basename cut wc date od expr tee ls chmod mv sleep true false".split()


@unittest.skipUnless(SH and HAS_OPENSSL, "needs sh and openssl")
class OpensslOffer(unittest.TestCase):
    """Without openssl the installer offers its package through the package manager (a stub), and still never skips the check."""

    def setUp(self):
        self.box = Sandbox(self)
        self.key = self.box.dir / "test.pem"
        release_signing.openssl("ecparam", "-name", "prime256v1", "-genkey", "-noout", "-out", str(self.key))
        self.x, self.y = release_signing.public_coordinates(self.key)
        self.file = self.box.dir / "PairFree-9.9.9-linux-x86_64.tar.gz"
        self.file.write_bytes(b"the release")
        self.file.with_name(self.file.name + ".sig").write_bytes(release_signing.sign_bytes(self.key, b"the release"))
        # A PATH with the tools the installer uses and no openssl, which the stub package manager "installs".
        self.shadow = self.box.dir / "shadow"
        self.shadow.mkdir()
        for name in TOOLS:
            real = shutil.which(name)
            if real:
                (self.shadow / name).write_text(f'#!/bin/sh\nexec "{posix(real)}" "$@"\n', newline="\n")
                (self.shadow / name).chmod(0o755)
        self.log = self.box.dir / "pm.log"
        real_ssl = posix(release_signing.find_openssl())
        wrapper = self.shadow / "openssl"
        self.box.stub("apt-get", f'echo "apt-get $*" >> "{posix(self.log)}"\n'
                      f"printf '#!/bin/sh\nexec \"{real_ssl}\" \"$@\"\n' > \"{posix(wrapper)}\"\n"
                      f'chmod 755 "{posix(wrapper)}"\n')
        self.box.stub("sudo", f'echo "sudo $*" >> "{posix(self.log)}"\nexec "$@"\n')

    def verify(self, *args, **extra):
        env = self.box.env(PAIRFREE_PM="apt-get", PAIRFREE_TEST_KEY_X=self.x, PAIRFREE_TEST_KEY_Y=self.y, **extra)
        env["PATH"] = os.pathsep.join([str(self.box.stubs), str(self.shadow)])
        return subprocess.run([SH, posix(self.box.release / "install.sh"), *args, "--verify", posix(self.file)], capture_output=True, text=True, env=env,
                              stdin=subprocess.DEVNULL, cwd=self.box.dir)

    def installed(self) -> bool:
        return self.log.exists() and "install -y openssl" in self.log.read_text()

    def test_yes_to_the_prompt_installs_and_verifies(self):
        done = self.verify(PAIRFREE_ANSWER="y")
        self.assertEqual(0, done.returncode, done.stderr + done.stdout)
        self.assertIn("openssl is needed", done.stderr)
        self.assertTrue(self.installed())
        self.assertIn("signature matches", done.stdout)

    def test_no_refuses_without_installing(self):
        done = self.verify(PAIRFREE_ANSWER="n")
        self.assertEqual(1, done.returncode)
        self.assertFalse(self.installed())
        self.assertIn("install -y openssl", done.stderr)
        self.assertNotIn("signature matches", done.stdout)

    def test_not_a_terminal_without_yes_prints_the_command_and_stops(self):
        done = self.verify()
        self.assertEqual(1, done.returncode)
        self.assertFalse(self.installed())
        self.assertIn("install -y openssl", done.stderr)

    def test_yes_option_installs_at_once(self):
        done = self.verify("--yes")
        self.assertEqual(0, done.returncode, done.stderr + done.stdout)
        self.assertTrue(self.installed())
        self.assertIn("signature matches", done.stdout)

    def test_a_bad_signature_still_fails_after_installing(self):
        self.file.write_bytes(b"changed")
        done = self.verify("--yes")
        self.assertEqual(1, done.returncode)
        self.assertIn("does not match", done.stderr)

    def test_no_package_manager_refuses(self):
        env = self.box.env(PAIRFREE_OS_RELEASE=posix(self.box.dir / "none"), PAIRFREE_TEST_KEY_X=self.x, PAIRFREE_TEST_KEY_Y=self.y)
        env["PATH"] = str(self.shadow)
        done = subprocess.run([SH, posix(self.box.release / "install.sh"), "--yes", "--verify", posix(self.file)], capture_output=True, text=True, env=env,
                              stdin=subprocess.DEVNULL, cwd=self.box.dir)
        self.assertEqual(1, done.returncode)
        self.assertIn("no known package manager", done.stderr)



if __name__ == "__main__":
    unittest.main()
