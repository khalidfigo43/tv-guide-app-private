import unittest

from generate_fresh_daily_schedules import is_generic_title


class GenericTitleTest(unittest.TestCase):
    def test_kinds_and_episode_numbers_are_generic(self):
        for t in ("فيلم عربي", "وثائقي", "فيلم  وثائقي", "الحلقة 23", "حلقة 4", "الأخبار", "نشرة الأخبار", "فقرة غنائية"):
            self.assertTrue(is_generic_title(t), t)

    def test_real_titles_are_not(self):
        for t in ("122", "الفرح", "حلقة الراقصة", "حب في الزنزانة", "فيلم عربي أنا", "بوحة", "أخبار الأهلي", None, ""):
            self.assertFalse(is_generic_title(t), t)


if __name__ == "__main__":
    unittest.main()
