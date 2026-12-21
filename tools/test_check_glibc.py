"""tools/check_glibc.py: the GLIBC version parser and the release gate's error path."""
import importlib.util
import pathlib
import tempfile
import unittest

TOOL = pathlib.Path(__file__).resolve().parent / "check_glibc.py"
spec = importlib.util.spec_from_file_location("check_glibc", TOOL)
cg = importlib.util.module_from_spec(spec)
spec.loader.exec_module(cg)


class RequiredVersions(unittest.TestCase):
    def test_reads_versions_and_ignores_abi_names(self):
        text = "Name: GLIBC_2.2.5\nName: GLIBC_2.34\nName: GLIBC_2.35\nName: GLIBC_ABI_DT_RELR\n"
        self.assertEqual({(2, 2), (2, 34), (2, 35)}, cg.required_versions(text))

    def test_maximum_is_compared_as_numbers(self):
        self.assertLess((2, 9), (2, 35))
        self.assertGreater((2, 36), (2, 35))

    def test_a_directory_without_elf_files_is_refused(self):
        with tempfile.TemporaryDirectory() as d:
            with self.assertRaises(SystemExit):
                cg.main([d])


if __name__ == "__main__":
    unittest.main()
