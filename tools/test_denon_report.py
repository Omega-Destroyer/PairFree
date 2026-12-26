"""Denon's identity replies include serials and the number shown in the paired name."""
import json
from pathlib import Path
import unittest

DATA = Path(__file__).resolve().parent.parent / "data/denon"


class DenonReport(unittest.TestCase):
    def test_perl_identity_is_synthetic(self):
        vectors = json.loads((DATA / "test_vectors.json").read_text(encoding="utf-8"))["perl_pro"]
        info, extended = [bytes.fromhex(v["rx"])[9:] for v in vectors[:2]]
        self.assertEqual(int.from_bytes(info[:4], "big"), 70_000_000)
        self.assertEqual(extended[:8], info)
        self.assertEqual(extended[8:14], info[:4] + b"\0\0")
        self.assertEqual(int.from_bytes(extended[14:18], "big"), 70_000_001)

    def test_reports_hold_no_raw_information_replies(self):
        for path in (DATA / "reports").glob("perl*.txt"):
            text = path.read_text(encoding="utf-8").lower()
            self.assertNotRegex(text, r"perl(?: pro)? \d{3}\b|\b\d{8}\b|(?:[0-9a-f]{2}:){5}[0-9a-f]{2}")
            self.assertNotRegex("".join(text.split()), r"68728(?:001|162)00")
