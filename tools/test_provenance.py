import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import provenance_audit


class Provenance(unittest.TestCase):
    def test_every_open_source_command_has_app_evidence_or_is_unverified(self):
        problems, _ = provenance_audit.audit()
        self.assertEqual([], problems, "\n".join(problems))

    def test_the_unverified_list_is_small_and_explained(self):
        # Raise this only with the owner: every entry is a command PairFree may send that no vendor app of ours holds.
        _, unverified = provenance_audit.audit()
        self.assertLessEqual(len(unverified), 1, [name for _, name, _ in unverified])


if __name__ == "__main__":
    unittest.main()
