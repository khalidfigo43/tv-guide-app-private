import json
import unittest
from pathlib import Path

from collectors.titles import clean_titles, is_unnamed, split_episode

CASES = json.loads((Path(__file__).parent / "title_cases.json").read_text(encoding="utf-8"))


class TitlesTest(unittest.TestCase):
    def test_shared_cases(self):
        for t in CASES["unnamed"]:
            self.assertTrue(is_unnamed(t), t)
        for t in CASES["named"]:
            self.assertFalse(is_unnamed(t), t)

    def test_episode_number_is_split_off_the_show(self):
        for title, name in (("لوست (موسم 5، حلقة15)", "لوست"), ("Tiny Tales Season 1 Episode 10", "Tiny Tales"),
                            ("ذا غايم ريفيلد: حلقة 4", "ذا غايم ريفيلد"), ("غرفة الأخبار-الحلقة 1 إعادة", "غرفة الأخبار")):
            self.assertEqual(split_episode(title)[0], name)
        for title in ("الموسم الأخير: حلقة 4", "الحلقة 23", "حلقة الراقصة", "الفرح"):
            self.assertEqual(split_episode(title), (title, None))

    def test_clean_titles_counts_per_source(self):
        items = [{"source": "x", "title": "لوست (موسم 5، حلقة15)", "overview": "وصف"}, {"source": "x", "title": "الحلقة 3"}]
        self.assertEqual(clean_titles(items), {"x": (1, 2)})
        self.assertEqual((items[0]["title"], items[0]["overview"]), ("لوست", "موسم 5، حلقة15 - وصف"))


if __name__ == "__main__":
    unittest.main()
