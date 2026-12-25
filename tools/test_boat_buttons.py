"""boAt's per-product button lists: the Kotlin is fresh and every listed function has words."""
import json
import unittest

import gen_boat_buttons as gen


class BoatButtons(unittest.TestCase):
    def test_kotlin_is_fresh(self):
        data = json.loads(gen.DATA.read_text(encoding="utf-8"))
        self.assertEqual(gen.OUT.read_text(encoding="utf-8").replace("\r\n", "\n"), gen.kotlin(data))

    def test_every_function_has_words_and_every_model_of_the_family_a_table(self):
        data = json.loads(gen.DATA.read_text(encoding="utf-8"))
        words = json.loads((gen.ROOT / "data/boat/rows.json").read_text(encoding="utf-8"))["options"]["t_boat_key"]
        models = json.loads((gen.ROOT / "data/boat/commands.json").read_text(encoding="utf-8"))["models"]
        for family in gen.FAMILIES:
            for table in data[family].values():
                for options in table.values():
                    self.assertFalse(set(options) - set(words), family)
            self.assertIn("*", data[family])
        for model in models:
            if model["transport"] in ("wuqi", "airoha"):
                self.assertIn(model["name"], data[model["transport"]])
            if model["transport"] == "bes":
                self.assertIn(model["name"], data["bes"])


if __name__ == "__main__":
    unittest.main()
