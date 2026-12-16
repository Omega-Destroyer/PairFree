"""The saved QCY device reports keep no paired phone's address or name (issue #190, review of pull request #359)."""
import re
import unittest
from pathlib import Path

REPORTS = Path(__file__).resolve().parent.parent / "data" / "qcy" / "reports"


class QcyReportPrivacy(unittest.TestCase):
    def test_no_phone_list_and_a_masked_status_address(self):
        for path in sorted(REPORTS.glob("*.txt")):
            for line in path.read_text(encoding="utf-8").splitlines():
                m = re.match(r"\s*([0-9A-Fa-f]{2}):\s*(.*)$", line)
                if not m:
                    continue
                item, value = m.group(1).upper(), m.group(2).split()
                self.assertNotEqual(item, "4D", f"{path.name}: the phone list holds each phone's address and name")
                if item == "4F":
                    self.assertEqual(value[3:6], ["00", "00", "00"], f"{path.name}: item 4F holds a phone's address; keep its first three bytes only")


if __name__ == "__main__":
    unittest.main()
