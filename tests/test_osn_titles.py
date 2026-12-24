import unittest

from collectors.osn.collector import osn_titles


class OsnTitlesTest(unittest.TestCase):
    def test_episode_is_listed_under_its_show(self):
        prog = {
            "title": "Episode 23", "programType": "episode",
            "titleLocalized": {"ar": "الحلقة 23", "en": "Episode 23"},
            "osnprogram$seriesTitleLocalized": {"ar": "آخر الشهر", "en": "A'akher Al Shahr"},
            "descriptionLocalized": {"ar": "يواجه صالح التزامات هائلة."},
        }
        self.assertEqual(osn_titles(prog), ("آخر الشهر", "A'akher Al Shahr", "الحلقة 23 - يواجه صالح التزامات هائلة."))

    def test_same_name_is_not_repeated_in_overview(self):
        prog = {"title": "Chopped", "titleLocalized": {"ar": "تشوبد"},
                "osnprogram$seriesTitleLocalized": {"ar": "تشوبد", "en": "Chopped"},
                "descriptionLocalized": {"ar": "وصف"}}
        self.assertEqual(osn_titles(prog), ("تشوبد", "Chopped", "وصف"))

    def test_film_keeps_its_own_title(self):
        prog = {"title": "Dune", "titleLocalized": {"ar": "كثيب"}, "descriptionLocalized": {"en": "x"}}
        self.assertEqual(osn_titles(prog), ("كثيب", "Dune", "x"))


if __name__ == "__main__":
    unittest.main()
