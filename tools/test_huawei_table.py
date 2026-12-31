"""The Huawei page's table must match data/huawei/devices.json and the reports filed under data/huawei/reports."""
import unittest

import gen_huawei_table as gen


class HuaweiTable(unittest.TestCase):
    def test_page_is_up_to_date(self):
        text = gen.PAGE.read_text(encoding="utf-8")
        start, end = text.index(gen.START), text.index(gen.END) + len(gen.END)
        self.assertEqual(text[start:end], gen.table(), "run python tools/gen_huawei_table.py")

    def test_summary(self):
        s = gen.summary()
        self.assertEqual(len(gen.products()), s["models"])
        self.assertEqual(["FreeBuds 5i", "HUAWEI Eyewear 2"], s["tested"])

    def test_reported_model_links_its_report(self):
        rows = gen.table().splitlines()
        eyewear = next(r for r in rows if "HUAWEI Eyewear 2" in r)
        self.assertIn('href="../../data/huawei/reports/HUAWEI_Eyewear_2_5.0.0.178.txt"', eyewear)
        self.assertIn("<td>Tested</td>", eyewear)
        other = next(r for r in rows if "<td>HUAWEI Eyewear II</td>" in r)
        self.assertIn("<td>Awaiting PairFree hardware test</td>", other)


if __name__ == "__main__":
    unittest.main()
