"""tools/verify_all.py reads Gradle and unittest logs correctly and plans every platform."""
import unittest

import verify_all as v


class VerifyAll(unittest.TestCase):
    def test_a_utf16_log_is_read(self):
        self.assertIn("BUILD SUCCESSFUL", v.decode("BUILD SUCCESSFUL in 3s".encode("utf-16")))

    def test_a_successful_build_and_a_passing_test_run_are_ok(self):
        self.assertEqual((True, []), v.summarize("> Task :app:test\n\nBUILD SUCCESSFUL in 1m 2s\n"))
        self.assertEqual((True, []), v.summarize("Ran 5 tests in 0.1s\n\nOK\n"))

    def test_failures_are_named(self):
        ok, why = v.summarize("MoondropSessionTest > aTest() FAILED\n    org.opentest4j.AssertionFailedError at X.kt:12\n> Task :protocol:test FAILED\nBUILD FAILED in 40s\n")
        self.assertFalse(ok)
        self.assertTrue(any("aTest()" in line for line in why))
        ok, why = v.summarize("e: file:///x/Y.kt:3:4 Unresolved reference: Z\nBUILD FAILED in 9s\n")
        self.assertFalse(ok)
        self.assertTrue(any(line.startswith("e: ") for line in why))
        self.assertEqual((False, ["no BUILD SUCCESSFUL in the log"]), v.summarize("nothing useful\n"))

    def test_a_log_with_any_failed_build_is_a_failure(self):
        # Two runs writing one log once left a BUILD FAILED above a BUILD SUCCESSFUL, and it counted as ok.
        ok, why = v.summarize("BUILD FAILED in 1m\n\nBUILD SUCCESSFUL in 2m\n")
        self.assertFalse(ok)
        self.assertTrue(any("BUILD FAILED" in line for line in why))

    def test_every_platform_has_a_step(self):
        plan = v.steps(v.ROOT)
        self.assertEqual({"python", "android", "windows", "linux"}, set(plan))
        self.assertIn(":app:lintDebug", plan["android"][0])
        self.assertIn("-x compileIcon", plan["linux"][0][-1])

    def test_the_nas_is_refused(self):
        self.assertEqual(2, v.main(["--root", "X:/Coding/PairFree/PairFree"]))


if __name__ == "__main__":
    unittest.main()
