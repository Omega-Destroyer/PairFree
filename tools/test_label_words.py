"""The desktop apps' gesture and side names (desktop/shell/.../LabelWords.kt) are made from the Android app's ui/Labels.kt by tools/gen_label_words.py."""
import unittest
from pathlib import Path

import gen_label_words as g

ROOT = Path(__file__).resolve().parent.parent


class LabelWords(unittest.TestCase):
    def test_label_words_are_current(self):
        target = ROOT / "desktop/shell/src/commonMain/kotlin/LabelWords.kt"
        self.assertEqual(g.generate(), target.read_text(encoding="utf-8").replace("\r\n", "\n"), "LabelWords.kt is stale: run python tools/gen_label_words.py")


if __name__ == "__main__":
    unittest.main()
